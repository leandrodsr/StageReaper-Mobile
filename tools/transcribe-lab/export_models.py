"""Etapa 7.4 — exporta o HTDemucs (4 e 6 fontes) para ONNX, gera os pacotes do app e mede qualidade/tempo.

Roda no GitHub Actions (workflow "Modelos do Estúdio"): os pesos vêm do servidor oficial do Demucs e os
arquivos gerados vão para um Release do GitHub — nada entra no repositório.

Pacotes:
  • Rápido  (htdemucs, 4 fontes): MatMul do transformer em INT8 dinâmico + demais pesos guardados em FP16.
  • Estúdio HD (htdemucs_6s, 6 fontes): todos os pesos guardados em FP16.
Nos dois casos o cálculo é FP32 no aparelho (os Cast dos pesos são dobrados pelo ONNX Runtime ao abrir a sessão),
então a qualidade fica igual à do modelo original — só o download encolhe.

A cadeia STFT → rede → iSTFT → soma ponderada usa a MESMA biblioteca C++ do app (libtx.so via ctypes), e a
paridade com o PyTorch é medida na mesma execução.
"""
import argparse, gc, hashlib, json, os, subprocess, sys, time
import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper
import onnxruntime as ort
from onnxruntime.quantization import QuantType, quantize_dynamic

sys.path.insert(0, os.path.dirname(__file__))
import txlib  # noqa: E402

SEG = 343980
BINS, FRAMES = 2048, 336


def sha256(path):
    h = hashlib.sha256()
    with open(path, 'rb') as f:
        for b in iter(lambda: f.read(1 << 20), b''):
            h.update(b)
    return h.hexdigest()


def export(name, out_path):
    import torch
    import torch.nn.functional as F
    from demucs.pretrained import get_model
    from demucs.htdemucs import HTDemucs, standalone_magnitude, standalone_spec
    model = get_model(name)
    core = model if isinstance(model, HTDemucs) else model.models[0]
    core.eval()
    seg = int(core.segment * core.samplerate)
    assert seg == SEG, seg
    x = torch.randn(1, 2, SEG)
    x = F.pad(x, (0, seg - x.shape[-1]))
    mag = standalone_magnitude(standalone_spec(x))
    torch.onnx.export(core, (x, mag), out_path, export_params=True, opset_version=17, do_constant_folding=True,
                      input_names=['mix', 'spec'], output_names=['spec_out', 'wave_out'])
    return core, list(core.sources)


def fp16_storage(src, dst, min_elems=256):
    """Guarda pesos float32 como float16 + Cast(FLOAT): download pela metade, cálculo FP32 no aparelho."""
    m = onnx.load(src)
    g = m.graph
    new_inits, casts = [], []
    for init in g.initializer:
        if init.data_type == TensorProto.FLOAT and int(np.prod(init.dims)) >= min_elems:
            arr = numpy_helper.to_array(init).astype(np.float16)
            h = numpy_helper.from_array(arr, init.name + '__fp16')
            new_inits.append(h)
            casts.append(helper.make_node('Cast', [h.name], [init.name], to=TensorProto.FLOAT, name=init.name + '__cast'))
        else:
            new_inits.append(init)
    del g.initializer[:]
    g.initializer.extend(new_inits)
    nodes = list(g.node)
    del g.node[:]
    g.node.extend(casts + nodes)
    onnx.save(m, dst)


def session(path, threads):
    o = ort.SessionOptions()
    o.intra_op_num_threads = threads
    # Pico de memória menor (igual ao app): sem arena e sem plano de memória
    o.enable_cpu_mem_arena = False
    o.enable_mem_pattern = False
    o.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
    return ort.InferenceSession(path, o, providers=['CPUExecutionProvider'])


def separate(sess, left, right, sources):
    """Mesma cadeia do app (DemucsJob em C++) → fontes mono 22,05 kHz + tempo por janela."""
    n = len(left)
    job = txlib.lib.tx_job_new(left, right, n, sources)
    segs = txlib.lib.tx_job_segments(job)
    mix = np.zeros(2 * SEG, np.float32)
    spec = np.zeros(4 * BINS * FRAMES, np.float32)
    t0 = time.time()
    for k in range(segs):
        txlib.lib.tx_job_prepare(job, k, mix, spec)
        so, wo = sess.run(['spec_out', 'wave_out'], {'mix': mix.reshape(1, 2, SEG), 'spec': spec.reshape(1, 4, BINS, FRAMES)})
        txlib.lib.tx_job_consume(job, k, np.ascontiguousarray(so, np.float32).ravel(),
                                 np.ascontiguousarray(wo, np.float32).ravel())
    dt = (time.time() - t0) / max(1, segs)
    out = []
    buf = np.zeros(n, np.float32)
    for s in range(sources):
        k = txlib.lib.tx_job_source(job, s, buf, n)
        out.append(buf[:k].copy())
    txlib.lib.tx_job_free(job)
    return out, dt


def torch_reference(core, left, right):
    """demucs.apply.apply_model (fork com STFT fora da rede) — referência de paridade."""
    import torch
    from demucs.apply import apply_model
    wav = torch.from_numpy(np.stack([left, right]))
    ref = wav.mean(0)
    mean, std = ref.mean(), ref.std()
    with torch.no_grad():
        out = apply_model(core, ((wav - mean) / std)[None], shifts=0, split=True, overlap=0.25)[0]
    out = out * std + mean
    mono = out.mean(1).numpy()  # [S, n]
    return [txlib.resample(m.astype(np.float32), 44100, 22050) for m in mono]


def snr(ref, est):
    n = min(len(ref), len(est))
    e = ref[:n] - est[:n]
    return 10 * np.log10((np.sum(ref[:n] ** 2) + 1e-12) / (np.sum(e ** 2) + 1e-12))


def musdb_tracks(limit):
    try:
        import musdb
        db = musdb.DB(download=True, subsets='test')
        return db.tracks[:limit]
    except Exception as exc:  # zenodo fora do ar: a bancada segue só com paridade
        print('MUSDB indisponível:', exc)
        return []


PACKAGES = [
    dict(id='fast', name='htdemucs', file='stagereaper_demucs4_fast.onnx', label='Rápido (4 stems)', int8=True),
    dict(id='hd', name='htdemucs_6s', file='stagereaper_demucs6_hd.onnx', label='Estúdio HD (6 stems)', int8=False),
]


def mem(tag):
    try:
        with open('/proc/self/status') as f:
            rss = [l for l in f if l.startswith('VmRSS')][0].split()[1]
        print(f'[{tag}] RSS {int(rss) // 1024} MB', flush=True)
    except Exception:
        pass


def one(p, out_dir, ntracks, threads):
    tmp = os.path.join(out_dir, 'tmp')
    os.makedirs(tmp, exist_ok=True)
    rng = np.random.default_rng(7)
    probe_l = (rng.standard_normal(44100 * 10) * 0.1).astype(np.float32)
    probe_r = (np.roll(probe_l, 300) * 0.8 + rng.standard_normal(44100 * 10).astype(np.float32) * 0.02).astype(np.float32)

    fp32 = os.path.join(tmp, p['name'] + '_fp32.onnx')
    core, sources = export(p['name'], fp32)
    print(p['name'], 'exportado:', os.path.getsize(fp32) // 1_000_000, 'MB', flush=True)
    mem('export')
    ref_t = torch_reference(core, probe_l, probe_r)
    del core
    gc.collect()
    mem('torch-ref')
    onnx.checker.check_model(fp32)
    final = os.path.join(out_dir, p['file'])
    if p['int8']:
        q = os.path.join(tmp, p['name'] + '_int8.onnx')
        quantize_dynamic(fp32, q, weight_type=QuantType.QInt8, op_types_to_quantize=['MatMul'])
        fp16_storage(q, final)
        os.remove(q)
    else:
        fp16_storage(fp32, final)
    print(p['file'], 'empacotado:', os.path.getsize(final) // 1_000_000, 'MB', flush=True)
    mem('pack')

    tracks = musdb_tracks(ntracks)
    results = {}
    for tag, path in (('fp32', fp32), ('pacote', final)):
        sess = session(path, threads)
        out, sec = separate(sess, probe_l, probe_r, len(sources))
        results[tag] = dict(parity=float(np.mean([snr(r, o) for r, o in zip(ref_t, out)])), sec=sec, sdr={})
        for t in tracks:
            mixw = t.audio.T.astype(np.float32)
            est, _ = separate(sess, mixw[0].copy(), mixw[1].copy(), len(sources))
            for i, src in enumerate(sources):
                if src in t.targets:
                    gt = txlib.resample(t.targets[src].audio.mean(1).astype(np.float32), 44100, 22050)
                    results[tag]['sdr'].setdefault(src, []).append(snr(gt, est[i]))
        del sess
        gc.collect()
        mem('ort-' + tag)
    entry = dict(id=p['id'], label=p['label'], model=p['name'], file=p['file'], sources=sources,
                 bytes=os.path.getsize(final), sha256=sha256(final), fp32_bytes=os.path.getsize(fp32),
                 parity_torch_vs_onnx_fp32_db=round(results['fp32']['parity'], 1),
                 parity_torch_vs_package_db=round(results['pacote']['parity'], 1),
                 seconds_per_7_8s_window=round(results['pacote']['sec'], 2), threads=threads, musdb_tracks=len(tracks),
                 sdr_db={src: {tag: round(float(np.median(results[tag]['sdr'][src])), 2) for tag in results}
                         for src in results['fp32']['sdr']})
    os.remove(fp32)
    with open(os.path.join(out_dir, p['id'] + '.json'), 'w') as f:
        json.dump(entry, f, indent=2, ensure_ascii=False)
    print(json.dumps(entry, indent=2, ensure_ascii=False), flush=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('out_dir')
    ap.add_argument('--tracks', type=int, default=6)
    ap.add_argument('--threads', type=int, default=4)
    ap.add_argument('--one', default=None)
    a = ap.parse_args()
    os.makedirs(a.out_dir, exist_ok=True)
    if a.one:
        one(next(p for p in PACKAGES if p['id'] == a.one), a.out_dir, a.tracks, a.threads)
        return
    # Um processo por pacote: a memória do PyTorch é devolvida entre as exportações
    report = dict(onnxruntime=ort.__version__, packages=[])
    for p in PACKAGES:
        subprocess.run([sys.executable, __file__, a.out_dir, '--tracks', str(a.tracks), '--threads', str(a.threads),
                        '--one', p['id']], check=True)
        with open(os.path.join(a.out_dir, p['id'] + '.json')) as f:
            report['packages'].append(json.load(f))
    with open(os.path.join(a.out_dir, 'models.json'), 'w') as f:
        json.dump(report, f, indent=2, ensure_ascii=False)


if __name__ == '__main__':
    main()
