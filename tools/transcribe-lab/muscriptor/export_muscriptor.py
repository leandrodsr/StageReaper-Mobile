"""Exporta o MuScriptor (Kyutai × Mirelo) para ONNX sem passar pelo exportador do PyTorch.

Lê o model.safetensors tensor a tensor e monta dois grafos com onnx.helper:
  cond.onnx  log-mel [501, 512] (5 s a 16 kHz) -> prefixo [503, D] = projeção do mel + linha "dataset" + linha "instrumento"
  lm.onnx    inp [T, D] (embeddings já somados no host), start int64[1], kv f16 [L, 2, H, Cap, Dh]
             -> logits [1, card] (última linha), kv_new f16 [L, 2, H, T, Dh]
O mesmo lm.onnx faz o prefill do bloco (T = 503 + prólogo) e cada passo (T = 1); o cache vive no host e é jogado fora
a cada bloco de 5 s. Pesos das camadas em MatMulNBits (8 bits, bloco 32, só pesos; ativações em fp32) ou fp16.
Também grava emb.f16 (tabela de tokens) e muscriptor.json (dimensões + vocabulário). Pesos: CC BY-NC 4.0."""
import json, math, os, sys, numpy as np, onnx
from onnx import helper as H, TensorProto as TP, numpy_helper as NH
from safetensors import safe_open

src, out, mode = sys.argv[1], sys.argv[2], sys.argv[3]          # mode: q4 | dq8 | fp16
PFX = sys.argv[4] if len(sys.argv) > 4 else ''                  # prefixo dos arquivos no Release (ex.: muscriptor_small_)
cfg = json.load(open(os.path.join(os.path.dirname(src), 'config.json')))
D, NH_, L, CARD = cfg['dim'], cfg['num_heads'], cfg['num_layers'], cfg['card']
DH = D // NH_
os.makedirs(out, exist_ok=True)
f = safe_open(src, framework='np')
raw_keys = list(f.keys())
def canon(k):   # mesmo remapeamento do muscriptor (_remap_single_codebook_keys): emb.0.* → emb.*, linears.0.* → linear.*
    for a, b in (('emb.0.', 'emb.'), ('linears.0.', 'linear.')):
        if k.startswith(a): return b + k[len(a):]
    return k
alias = {canon(k): k for k in raw_keys}; keys = list(alias)
print('tensores', len(keys)); [print(' ', k, '<-', alias[k], f.get_slice(alias[k]).get_shape()) for k in keys if '.layers.' not in k]
def T(name): return f.get_tensor(alias[name]).astype(np.float32)
def find(suffix):
    c = [k for k in keys if k == suffix or k.endswith('.' + suffix)]
    assert len(c) == 1, (suffix, c); return c[0]

inits, nodes = [], []
def const(name, arr): inits.append(NH.from_array(np.asarray(arr), name)); return name
_n = [0]
def nm(p): _n[0] += 1; return f'{p}_{_n[0]}'
def node(op, ins, outs=None, domain=None, **kw):
    outs = outs or [nm(op)]
    nodes.append(H.make_node(op, ins, outs, domain=domain, **kw) if domain else H.make_node(op, ins, outs, **kw)); return outs[0] if len(outs) == 1 else outs

def linear(x, w, tag, bias=None):
    """x [.., K] @ w[N, K]^T.  q4: MatMulNBits 4 bits/bloco 32 (só pesos, simétrico, ativações fp32);
    dq8: int8 por coluna + ativação quantizada dinamicamente (DynamicQuantizeLinear + MatMulInteger, ops padrão);
    fp16: pesos fp16 convertidos na hora."""
    N, K = w.shape
    if mode == 'q4' and K % 32 == 0:
        bs = 32; nb = K // bs; blk = w.reshape(N, nb, bs)
        s = np.abs(blk).max(-1) / 7.0; s[s == 0] = 1e-8
        q = np.clip(np.round(blk / s[..., None]) + 8, 0, 15).astype(np.uint8)
        packed = (q[:, :, 0::2] | (q[:, :, 1::2] << 4)).astype(np.uint8)
        y = node('MatMulNBits', [x, const(tag + '_q', packed), const(tag + '_s', s.astype(np.float32).ravel())], domain='com.microsoft',
                 K=K, N=N, bits=4, block_size=bs, accuracy_level=0)
    elif mode == 'dq8':
        s = np.abs(w).max(1) / 127.0; s[s == 0] = 1e-8                       # [N] por coluna de saída
        q = np.clip(np.round(w / s[:, None]), -127, 127).astype(np.int8).T.copy()   # [K, N]
        xq, xs, xz = node('DynamicQuantizeLinear', [x], outs=[nm('xq'), nm('xs'), nm('xz')])
        acc = node('MatMulInteger', [xq, const(tag + '_q', q), xz, const(tag + '_z', np.zeros(N, np.int8))])
        y = node('Mul', [node('Mul', [node('Cast', [acc], to=TP.FLOAT), xs]), const(tag + '_s', s.astype(np.float32))])
    else:
        wt = const(tag + '_w', w.T.astype(np.float16)); y = node('MatMul', [x, node('Cast', [wt], to=TP.FLOAT)])
    return node('Add', [y, const(tag + '_b', bias.astype(np.float32))]) if bias is not None else y

def layernorm(x, w, b, tag): return node('LayerNormalization', [x, const(tag + '_g', w), const(tag + '_be', b)], axis=-1, epsilon=1e-5)

# ---------------- lm.onnx ----------------
inp = H.make_tensor_value_info('inp', TP.FLOAT, ['T', D])
start = H.make_tensor_value_info('start', TP.INT64, [1])
kv = H.make_tensor_value_info('kv', TP.FLOAT16, [L, 2, NH_, 'Cap', DH])
logits_o = H.make_tensor_value_info('logits', TP.FLOAT, [1, CARD])
kvn_o = H.make_tensor_value_info('kv_new', TP.FLOAT16, [L, 2, NH_, 'T', DH])

shp = node('Shape', ['inp']); Tn = node('Slice', [shp, const('c0', np.array([0])), const('c1', np.array([1]))])   # [1]
kshape = node('Shape', ['kv']); Cap = node('Slice', [kshape, const('c3', np.array([3])), const('c4', np.array([4]))])
Ts = node('Squeeze', [Tn, const('ax0', np.array([0]))]); Caps = node('Squeeze', [Cap, 'ax0'])
one = const('one64', np.array(1, np.int64)); zero = const('zero64', np.array(0, np.int64))
ar_T = node('Range', [zero, Ts, one])                                           # [T]
pos = node('Cast', [node('Add', [ar_T, 'start'])], to=TP.FLOAT)                  # [T]
half = D // 2
inv = const('inv_freq', (1.0 / (10000.0 ** (np.arange(half, dtype=np.float32) / (half - 1)))).astype(np.float32))
ph = node('Mul', [node('Unsqueeze', [pos, const('ax1', np.array([1]))]), inv])   # [T, half]
pe = node('Concat', [node('Cos', [ph]), node('Sin', [ph])], axis=-1)
x = node('Add', ['inp', pe])
# máscaras: passado (j < start) e causal no bloco novo
ar_C = node('Range', [zero, Caps, one])
mpast = node('Where', [node('Less', [ar_C, 'start']), const('z32', np.array(0, np.float32)), const('ninf', np.array(-1e9, np.float32))])  # [Cap]
ii = node('Unsqueeze', [ar_T, 'ax1']); jj = node('Unsqueeze', [ar_T, 'ax0'])
mnew = node('Where', [node('LessOrEqual', [jj, ii]), 'z32', 'ninf'])           # [T, T]
scale = const('scale', np.array(1.0 / math.sqrt(DH), np.float32))
kv_outs = []
P = 'transformer.layers.'
pre = find('transformer.layers.0.norm1.weight')[:-len('transformer.layers.0.norm1.weight')]
for l in range(L):
    g = lambda s: T(f'{pre}{P}{l}.{s}')
    h = layernorm(x, g('norm1.weight'), g('norm1.bias'), f'l{l}n1')
    qkv = linear(h, g('self_attn.in_proj_weight'), f'l{l}qkv')                  # [T, 3D] ordem (p h d)
    qkv = node('Reshape', [qkv, const(f'r3_{l}', np.array([-1, 3, NH_, DH]))])
    qkv = node('Transpose', [qkv], perm=[1, 2, 0, 3])                            # [3, H, T, Dh]
    nodes.append(H.make_node('Split', [qkv, const(f'sp{l}', np.array([1, 1, 1]))], [f'q{l}', f'k{l}', f'v{l}'], axis=0))
    q = node('Squeeze', [f'q{l}', 'ax0']); k = node('Squeeze', [f'k{l}', 'ax0']); v = node('Squeeze', [f'v{l}', 'ax0'])   # [H, T, Dh]
    kv_outs.append(node('Cast', [node('Concat', [node('Unsqueeze', [k, 'ax0']), node('Unsqueeze', [v, 'ax0'])], axis=0)], to=TP.FLOAT16))  # [2,H,T,Dh]
    lay = node('Gather', ['kv', const(f'li{l}', np.array(l, np.int64))], axis=0)  # [2, H, Cap, Dh] f16
    Kp = node('Cast', [node('Gather', [lay, zero], axis=0)], to=TP.FLOAT); Vp = node('Cast', [node('Gather', [lay, one], axis=0)], to=TP.FLOAT)
    qsc = node('Mul', [q, scale])
    sp_ = node('Add', [node('MatMul', [qsc, node('Transpose', [Kp], perm=[0, 2, 1])]), mpast])   # [H, T, Cap]
    sn_ = node('Add', [node('MatMul', [qsc, node('Transpose', [k], perm=[0, 2, 1])]), mnew])     # [H, T, T]
    pr = node('Softmax', [node('Concat', [sp_, sn_], axis=-1)], axis=-1)
    pp_ = node('Slice', [pr, const(f's0{l}', np.array([0])), Cap, const(f'sa{l}', np.array([2]))])
    pn_ = node('Slice', [pr, Cap, const(f'big{l}', np.array([2 ** 62])), f'sa{l}'])
    att = node('Add', [node('MatMul', [pp_, Vp]), node('MatMul', [pn_, v])])                    # [H, T, Dh]
    att = node('Reshape', [node('Transpose', [att], perm=[1, 0, 2]), const(f'rD{l}', np.array([-1, D]))])
    x = node('Add', [x, linear(att, g('self_attn.out_proj.weight'), f'l{l}o')])
    h2 = layernorm(x, g('norm2.weight'), g('norm2.bias'), f'l{l}n2')
    u = linear(h2, g('linear1.weight'), f'l{l}f1')
    u = node('Mul', [node('Mul', [u, const(f'h{l}', np.array(0.5, np.float32))]),
                     node('Add', [node('Erf', [node('Mul', [u, const(f'r2{l}', np.array(1 / math.sqrt(2), np.float32))])]), const(f'o{l}', np.array(1, np.float32))])])
    x = node('Add', [x, linear(u, g('linear2.weight'), f'l{l}f2')])
    print('camada', l, flush=True)
last = node('Gather', [x, node('Sub', [Tn, one])], axis=0)                       # [1, D]
last = layernorm(last, T(find('out_norm.weight')), T(find('out_norm.bias')), 'outn')
lw = T(find('linear.weight'))
nodes.append(H.make_node('MatMul', [last, const('head', lw.T.astype(np.float32))], ['logits']))
nodes.append(H.make_node('Concat', [node('Unsqueeze', [o, 'ax0']) for o in kv_outs], ['kv_new'], axis=0))
g_lm = H.make_graph(nodes, 'muscriptor_lm', [inp, start, kv], [logits_o, kvn_o], inits)
m = H.make_model(g_lm, opset_imports=[H.make_opsetid('', 17), H.make_opsetid('com.microsoft', 1)], ir_version=8)
onnx.save_model(m, os.path.join(out, PFX + 'lm.onnx'), save_as_external_data=True, all_tensors_to_one_file=True,
                location=PFX + 'lm.onnx.data', size_threshold=1024)
del m, g_lm; inits.clear(); nodes.clear()

# ---------------- cond.onnx ----------------
wp, bp = T(find('self_wav.output_proj.weight')), T(find('self_wav.output_proj.bias'))
ds = T(find('dataset_name.embed.weight'))[1]; inst = T(find('instrument_group.embed.weight'))[1]   # classe nula (None → 0 → +1)
mel = H.make_tensor_value_info('mel', TP.FLOAT, ['F', 512])
y = node('Add', [node('MatMul', ['mel', const('wp', wp.T.copy())]), const('bp', bp)])
# Como no original: máscara de comprimento = amostras/160 = 500 quadros válidos de 501 → a última linha vira zero
nF = node('Shape', ['mel']); nF = node('Slice', [nF, const('cz', np.array([0])), const('cu', np.array([1]))])
rows = node('Range', [const('z0', np.array(0, np.int64)), node('Squeeze', [nF, const('a0', np.array([0]))]), const('o1', np.array(1, np.int64))])
keepm = node('Cast', [node('Less', [rows, node('Squeeze', [node('Sub', [nF, const('o1b', np.array([1], np.int64))]), 'a0'])])], to=TP.FLOAT)
y = node('Mul', [y, node('Unsqueeze', [keepm, const('a1', np.array([1]))])])
nodes.append(H.make_node('Concat', [y, const('rows', np.stack([ds, inst]).astype(np.float32))], ['prefix'], axis=0))
g_c = H.make_graph(nodes, 'muscriptor_cond', [mel], [H.make_tensor_value_info('prefix', TP.FLOAT, ['P', D])], inits)
onnx.save_model(H.make_model(g_c, opset_imports=[H.make_opsetid('', 17)], ir_version=8), os.path.join(out, PFX + 'cond.onnx'))

emb = T(find('emb.weight')).astype(np.float16); emb.tofile(os.path.join(out, PFX + 'emb.f16'))
fb = f.get_tensor(find('mel_scale.fb')).astype(np.float32); win = f.get_tensor(find('spectrogram.window')).astype(np.float32)
np.savez(os.path.join(out, PFX + 'frontend.npz'), fb=fb, window=win)
json.dump(dict(dim=D, num_heads=NH_, num_layers=L, head_dim=DH, card=CARD, emb_rows=int(emb.shape[0]), initial_token=CARD,
               sample_rate=16000, segment_sec=5.0, n_fft=2048, hop=160, n_mels=512, log_eps=1e-6, mel_scale='htk',
               max_gen_len=2000, mask_from=1393, eos_id=1, quant=mode,
               vocab=[["PAD", 0], ["EOS", 0], ["UNK", 0]] + [["shift", i] for i in range(1001)] + [["pitch", i] for i in range(128)] +
                     [["velocity", 0], ["velocity", 1], ["tie", 0]] + [["program", i] for i in range(130)] + [["drum", i] for i in range(128)],
               license='CC BY-NC 4.0 (pesos MuScriptor, Kyutai x Mirelo); uso não comercial'),
          open(os.path.join(out, PFX + 'muscriptor.json'), 'w'))
print('ok', sorted((n, os.path.getsize(os.path.join(out, n))) for n in os.listdir(out)))
