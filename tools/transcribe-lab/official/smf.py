"""Leitor SMF mínimo: notas (início/fim em ticks), canal, programa, nome da pista; mapa de tempo."""
import struct
def vlq(b, i):
    v = 0
    while True:
        c = b[i]; i += 1; v = (v << 7) | (c & 0x7f)
        if c < 0x80: return v, i
def read(path):
    b = open(path, 'rb').read()
    assert b[:4] == b'MThd'
    fmt, ntr, div = struct.unpack('>HHH', b[8:14]); i = 8 + struct.unpack('>I', b[4:8])[0]
    tracks, tempos, sigs = [], [], []
    while i < len(b) and len(tracks) < ntr:
        if b[i:i+4] != b'MTrk': break
        L = struct.unpack('>I', b[i+4:i+8])[0]; j = i + 8; end = j + L; i = end
        t = 0; run = 0; name = ''; prog = {}; on = {}; notes = []; text = []
        while j < end:
            d, j = vlq(b, j); t += d; st = b[j]
            if st == 0xff:
                ty = b[j+1]; ln, k = vlq(b, j+2); data = b[k:k+ln]; j = k + ln
                if ty == 3: name = data.decode('latin1')
                elif ty == 0x51: tempos.append((t, 60e6 / int.from_bytes(data, 'big')))
                elif ty == 0x58: sigs.append((t, data[0], 2 ** data[1]))
                elif ty in (1, 5): text.append((t, data.decode('latin1')))
                continue
            if st in (0xf0, 0xf7):
                ln, k = vlq(b, j+1); j = k + ln; continue
            if st & 0x80: run = st; j += 1
            s = run; ch = s & 15; hi = s & 0xf0
            if hi in (0xc0, 0xd0): a = b[j]; j += 1; (prog.__setitem__(ch, a) if hi == 0xc0 else None); continue
            a, c = b[j], b[j+1]; j += 2
            if hi == 0x90 and c > 0: on.setdefault((ch, a), []).append((t, c))
            elif hi == 0x80 or (hi == 0x90 and c == 0):
                if on.get((ch, a)): st0, v = on[(ch, a)].pop(0); notes.append((st0, t, a, v, ch))
        tracks.append(dict(name=name, prog=prog, notes=sorted(notes), text=text))
    return dict(div=div, tracks=tracks, tempos=sorted(tempos) or [(0, 120.0)], sigs=sigs)
