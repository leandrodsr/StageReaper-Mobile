"""Paridade ONNX × PyTorch original: mel, logits do prefill e de passos, e tokens da decodificação gulosa."""
import sys, json, time, numpy as np, torch
sys.path.insert(0, sys.argv[3])
from safetensors import safe_open
from muscriptor.transcription_model import _build_model, _ModelConfig, _remap_single_codebook_keys, TranscriptionModel
from muscriptor.tokenizer.mt3 import MT3Tokenizer
from ort_muscriptor import OrtMuScriptor
src, onnx_dir = sys.argv[1], sys.argv[2]
cfg = json.load(open(src.rsplit('/', 1)[0] + '/config.json'))
big = cfg['num_layers'] >= 40
dtype = torch.float16 if big else torch.float32
torch.set_default_dtype(dtype)
model = _build_model(torch.device('cpu'), _ModelConfig(**{k: cfg[k] for k in ('dim', 'num_heads', 'num_layers', 'card')}))
torch.set_default_dtype(torch.float32)
params = dict(model.named_parameters()); params.update(dict(model.named_buffers()))
with safe_open(src, framework='pt') as f:
    for k in f.keys():
        k2 = _remap_single_codebook_keys({k: 0}).popitem()[0]
        with torch.no_grad(): params[k2].copy_(f.get_tensor(k).to(params[k2].dtype))
model.condition_provider.float(); model.eval()
tm = TranscriptionModel(model, MT3Tokenizer(instrument_vocabulary='MT3_FULL_PLUS', max_shift_steps=1001), torch.device('cpu'))
# clipe de teste: baixo serrilhado + acordes com harmônicos + bateria (bumbo com varredura, caixa, chimbal), 120 bpm
sr = 16000; t = np.arange(5 * sr) / sr; x = np.zeros_like(t); rng = np.random.default_rng(0)
def tone(m, dur, amp, nh=8, dec=2.0):
    tt = np.arange(int(dur * sr)) / sr; f0 = 440 * 2 ** ((m - 69) / 12)
    return amp * sum(np.sin(2 * np.pi * f0 * h * tt) / h for h in range(1, nh + 1)) * np.exp(-dec * tt)
def put(a, y):
    a = int(a * sr); y = y[: max(0, len(x) - a)]; x[a:a + len(y)] += y
for i, (root, ch) in enumerate([(36, (60, 64, 67)), (43, (59, 62, 67)), (45, (60, 64, 69)), (41, (60, 65, 69))]):
    for b in range(4): put(i * 1.25 + b * 0.3125, tone(root, 0.3, 0.25, 6, 4))
    for m in ch: put(i * 1.25, tone(m, 1.2, 0.12, 8, 1.5))
for k in range(10):
    tt = np.arange(int(0.15 * sr)) / sr
    if k % 2 == 0: put(k * 0.5, 0.6 * np.sin(2 * np.pi * (50 + 70 * np.exp(-tt * 30)) * tt) * np.exp(-tt * 20))
    else: put(k * 0.5, 0.35 * (rng.standard_normal(len(tt)) * np.exp(-tt * 25) + np.sin(2 * np.pi * 190 * tt) * np.exp(-tt * 30)))
for k in range(20):
    n = rng.standard_normal(800); n = np.diff(n, prepend=0) * np.exp(-np.arange(800) / 120); put(k * 0.25, 0.15 * n)
x = (x / np.abs(x).max() * 0.8).astype(np.float32)
om = OrtMuScriptor(onnx_dir, prefix=sys.argv[4] if len(sys.argv) > 4 else '')
cond = tm._build_conditions(torch.from_numpy(x)[None])
prep = model.condition_provider.tokenize(cond); ct = model.condition_provider(prep)
mel_t = model.condition_provider.conditioners['self_wav']._mel_embedding(prep['self_wav'])[0].numpy()
mel_o = om.logmel(x); print('mel max|Δ|', float(np.abs(mel_t - mel_o).max()), mel_t.shape, mel_o.shape)
# logits do prefill: sequência = [inicial]
with torch.no_grad():
    ref = model(torch.tensor([[cfg['card']]]), ct, first_step=True)[0, -1].float().numpy()
pre = om.cond.run(None, {'mel': mel_o})[0]
inp = np.concatenate([pre, om.emb[[cfg['card']]]], 0)
lo, cache = om.lm.run(None, {'inp': inp, 'start': np.array([0], np.int64), 'kv': np.zeros((om.L, 2, om.H, 1, om.Dh), np.float16)})
print('prefill logits max|Δ| %.4f (escala %.2f) argmax igual %s' % (np.abs(ref - lo[0]).max(), np.abs(ref).max(), ref[:1393].argmax() == lo[0][:1393].argmax()))
# decodificação gulosa: PyTorch × ORT (no large o PyTorch roda em fp16 na CPU, que é lento: 40 tokens bastam)
GEN = 40 if big else 400
t0 = time.time()
gen_t = []
for step in model.generate(prompt=None, conditions=cond, max_gen_len=GEN, use_sampling=False, cfg_coef=1.0, early_stop_on_token=1):
    v = int(step[0]);
    if v == 1: break
    gen_t.append(v)
tt = time.time() - t0; t0 = time.time()
gen_o = om.chunk(x, max_len=GEN); to = time.time() - t0
same = sum(1 for a, b in zip(gen_t, gen_o) if a == b); first_diff = next((i for i, (a, b) in enumerate(zip(gen_t, gen_o)) if a != b), None)
print(json.dumps(dict(tokens_torch=len(gen_t), tokens_ort=len(gen_o), iguais_mesma_posicao=same, primeira_diferenca=first_diff,
                      ms_por_token_torch=round(1000 * tt / max(1, len(gen_t)), 1), ms_por_token_ort=round(1000 * to / max(1, len(gen_o)), 1))))
print('torch', gen_t[:40]); print('ort  ', gen_o[:40])
