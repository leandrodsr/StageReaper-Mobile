"""Decodificação gulosa do MuScriptor em ONNX Runtime (referência para o porte Kotlin do app)."""
import json, os, numpy as np, onnxruntime as ort

class OrtMuScriptor:
    def __init__(self, d, threads=2, prefix=''):
        j = lambda n: os.path.join(d, prefix + n)
        self.cfg = json.load(open(j('muscriptor.json')))
        o = ort.SessionOptions(); o.intra_op_num_threads = threads
        self.cond = ort.InferenceSession(j('cond.onnx'), o)
        self.lm = ort.InferenceSession(j('lm.onnx'), o)
        c = self.cfg; self.D = c['dim']; self.L = c['num_layers']; self.H = c['num_heads']; self.Dh = c['head_dim']
        self.emb = np.fromfile(j('emb.f16'), np.float16).reshape(c['emb_rows'], self.D).astype(np.float32)
        fe = np.load(j('frontend.npz')); self.fb = fe['fb']; self.win = fe['window']
    def logmel(self, x):
        n, hop = 2048, 160
        xp = np.pad(x.astype(np.float32), (n // 2, n // 2), mode='reflect')
        F = 1 + (len(xp) - n) // hop
        idx = np.arange(n)[None] + hop * np.arange(F)[:, None]
        spec = np.abs(np.fft.rfft(xp[idx] * self.win, axis=1)).astype(np.float32)   # [F, 1025]
        return np.log(spec @ self.fb + 1e-6).astype(np.float32)                   # [F, 512]
    def chunk(self, x5, prompt=(), max_len=2000, forbidden=None):
        """x5: 80000 amostras 16 kHz. Devolve tokens gerados (sem EOS) incluindo o prólogo forçado."""
        prefix = self.cond.run(None, {'mel': self.logmel(x5)})[0]
        toks = [self.cfg['initial_token']] + list(prompt)
        inp = np.concatenate([prefix, self.emb[toks]], 0).astype(np.float32)
        kv0 = np.zeros((self.L, 2, self.H, 1, self.Dh), np.float16)
        logits, cache = self.lm.run(None, {'inp': inp, 'start': np.array([0], np.int64), 'kv': kv0})
        S = inp.shape[0]; out = list(prompt)
        for _ in range(max_len - len(prompt)):
            lg = logits[0].copy(); lg[self.cfg['mask_from']:] = -np.inf
            if forbidden is not None: lg[forbidden] = -np.inf
            t = int(lg.argmax())
            if t == self.cfg['eos_id']: break
            out.append(t)
            logits, kvn = self.lm.run(None, {'inp': self.emb[[t]], 'start': np.array([S], np.int64), 'kv': cache})
            cache = np.concatenate([cache, kvn], 3); S += 1
        return out
