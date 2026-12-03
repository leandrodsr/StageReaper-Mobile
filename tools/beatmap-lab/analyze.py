"""Analise independente (numpy/scipy) das faixas reais: energia por banda, ataque inicial,
tempograma de Fourier por janela e disputa entre candidatos 0.5x / 1x / 1.5x / 2x."""
import sys
import numpy as np
from scipy import signal

SR = 48000
HOP = 240  # 5 ms, igual ao analisador nativo
ER = SR / HOP


def load(path, ch=2):
    x = np.fromfile(path, dtype=np.int16).astype(np.float32) / 32768.0
    x = x.reshape(-1, ch).mean(axis=1)
    return x


def band_env(x, lo, hi):
    if lo is None:
        sos = signal.butter(4, hi, 'low', fs=SR, output='sos')
    elif hi is None:
        sos = signal.butter(4, lo, 'high', fs=SR, output='sos')
    else:
        sos = signal.butter(4, [lo, hi], 'band', fs=SR, output='sos')
    y = signal.sosfilt(sos, x)
    n = len(y) // HOP
    rms = np.sqrt((y[:n * HOP].reshape(n, HOP) ** 2).mean(axis=1) + 1e-12)
    return rms


def onset_from_env(rms):
    le = np.log1p(25 * rms)
    d = np.diff(le, prepend=le[0])
    return np.maximum(d, 0)


def fourier_tempo(on, t0, t1, bpms):
    seg = on[int(t0 * ER):int(t1 * ER)]
    seg = seg - seg.mean()
    t = np.arange(len(seg)) / ER
    out = []
    for b in bpms:
        f = b / 60.0
        out.append(np.abs(np.sum(seg * np.exp(-2j * np.pi * f * t))))
    return np.array(out)


def main(path, ch):
    x = load(path, ch)
    dur = len(x) / SR
    bands = {
        'grave 40-150': band_env(x, 40, 150),
        'medio 250-1.5k': band_env(x, 250, 1500),
        'agudo 3-8k': band_env(x, 3000, 8000),
    }
    full = band_env(x, 20, None) if False else None
    print(f'duracao {dur:.1f}s')
    for k, v in bands.items():
        db = 20 * np.log10(v + 1e-9)
        print(f'  {k:16s} mediana {np.median(db):6.1f} dB  p95 {np.percentile(db, 95):6.1f} dB')
    ons = {k: onset_from_env(v) for k, v in bands.items()}
    comb = sum(o / (o.max() + 1e-9) for o in ons.values())

    # ataque inicial: primeiro hop com energia total > -45 dBFS
    tot = np.sqrt(sum(v ** 2 for v in bands.values()))
    first = np.argmax(20 * np.log10(tot + 1e-9) > -45)
    print(f'  primeiro ataque > -45 dB: {first / ER:.3f}s')
    for k, o in ons.items():
        idx = np.argmax(o[first:first + int(2 * ER)]) + first
        print(f'    maior ataque {k:16s} nos 2s iniciais: {idx / ER:.3f}s')

    # tempograma por janela de 20 s (passo 10 s)
    bpms = np.arange(45, 240, 0.05)
    print('  janela   melhorBPM   forca  | por banda (grave/medio/agudo)')
    win = 20.0
    best_list = []
    for t0 in np.arange(0, dur - win, 10.0):
        tg = fourier_tempo(comb, t0, t0 + win, bpms)
        b = bpms[np.argmax(tg)]
        per = []
        for o in ons.values():
            tb = fourier_tempo(o, t0, t0 + win, bpms)
            per.append(bpms[np.argmax(tb)])
        best_list.append(b)
        print(f'  {t0:5.0f}s  {b:8.2f}  {tg.max():7.2f}  | ' + ' / '.join(f'{p:6.1f}' for p in per))

    # disputa global entre candidatos em torno de cada referencia
    tgall = fourier_tempo(comb, 0, dur, bpms)
    order = np.argsort(tgall)[::-1]
    picks = []
    for i in order:
        if all(abs(bpms[i] - p) > 1.5 for p in picks):
            picks.append(bpms[i])
        if len(picks) >= 8:
            break
    print('  picos globais do tempograma: ' + ', '.join(f'{p:.2f}({tgall[np.searchsorted(bpms, p)]:.0f})' for p in picks))
    for ref in picks[:1]:
        for r in (0.5, 2 / 3, 1.0, 1.5, 2.0):
            b = ref * r
            if 45 <= b <= 240:
                i = np.argmin(np.abs(bpms - b))
                lo, hi = max(0, i - 40), i + 40
                j = lo + np.argmax(tgall[lo:hi])
                print(f'    {r:.3f}x -> {bpms[j]:7.2f} BPM  forca {tgall[j]:.0f}')
    np.save(path + '.comb.npy', comb)
    for k, o in ons.items():
        np.save(path + '.' + k.split()[0] + '.npy', o)


if __name__ == '__main__':
    main(sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 2)
