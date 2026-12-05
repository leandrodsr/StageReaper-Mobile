"""Bancada oficial: MuScriptor (ONNX do Release models-v5) no VS completo → partes do app → grade → F1."""
import sys, types, time, pickle, json, numpy as np
sys.path.insert(0, '/home/claude/stubs'); sys.path.insert(0, '/home/claude/stagereaper-mobile/tools/transcribe-lab/muscriptor')
pk = types.ModuleType('muscriptor'); pk.__path__ = ['/home/claude/ext/muscriptor/muscriptor']; sys.modules['muscriptor'] = pk
ut = types.ModuleType('muscriptor.utils'); ut.__path__ = ['/home/claude/ext/muscriptor/muscriptor/utils']; sys.modules['muscriptor.utils'] = ut
bt = types.ModuleType('muscriptor.utils.beats'); bt.BAR_OFFSET_MARKER = 'bar_offset'; sys.modules['muscriptor.utils.beats'] = bt
from muscriptor.tokenizer.mt3 import MT3Tokenizer
from muscriptor.events import OpenNoteTracker, ChunkBoundary, decode_model_tokens, NoteStartEvent, NoteEndEvent
from ort_muscriptor import OrtMuScriptor
sys.path.insert(0, '/home/claude/bench'); import txlib
TOK = MT3Tokenizer(instrument_vocabulary='MT3_FULL_PLUS', max_shift_steps=1001)
PCM = {'kiss': '/home/claude/bench/vs.pcm', 'spring': '/home/claude/bench/spring.pcm'}
def transcribe(song, model_dir, prefix, threads=2, limit_chunks=None):
    om = OrtMuScriptor(model_dir, threads=threads, prefix=prefix)
    x = np.fromfile(PCM[song], np.int16).reshape(-1, 2).astype(np.float32).mean(1) / 32768
    x = txlib.resample(np.ascontiguousarray(x), 48000, 16000); seg = 80000
    n = int(np.ceil(len(x) / seg)) if limit_chunks is None else limit_chunks
    tracker = OpenNoteTracker(TOK._vocab, TOK.frame_rate); stream = []; ntok = 0; t0 = time.time()
    for i in range(n):
        b = ChunkBoundary(i * 5.0, (i + 1) * 5.0 if i + 1 < n else None); tracker.feed(b); stream.append(b)
        prompt = TOK.tie_section_token_ids(tracker.open_keys()) if i > 0 else []
        c = x[i * seg:(i + 1) * seg]; c = np.pad(c, (0, seg - len(c)))
        toks = om.chunk(c, prompt)
        for t in toks: tracker.feed(t)
        stream += toks; ntok += len(toks)
        if i % 5 == 0: print(f'  {song} bloco {i+1}/{n} tokens {ntok} {time.time()-t0:.0f}s', flush=True)
    names = {}
    from muscriptor.tokenizer.mt3 import MT3_FULL_PLUS_GROUP_NAMES
    for nm_, gid in MT3_FULL_PLUS_GROUP_NAMES.items():
        if gid in TOK.group_program_map and TOK.group_program_map[gid]: names[TOK.group_program_map[gid][0]] = nm_
    inst = lambda p: 'drums' if p == 128 else names.get(p, f'program_{p}')
    notes = []; opened = {}
    for ev in decode_model_tokens(iter(stream), TOK._vocab, inst, frame_rate=TOK.frame_rate):
        if isinstance(ev, NoteStartEvent): opened[ev.index] = ev
        elif isinstance(ev, NoteEndEvent):
            s = opened.pop(ev.start_event_index); notes.append((s.start_time, ev.end_time, s.pitch, s.instrument))
    return notes, dict(tokens=ntok, seconds=time.time() - t0, audio=len(x) / 16000, chunks=n)
if __name__ == '__main__':
    song, mdir, pfx = sys.argv[1], sys.argv[2], sys.argv[3]
    notes, info = transcribe(song, mdir, pfx)
    pickle.dump((notes, info), open(f'mus_{song}_{pfx.strip("_")}.pkl', 'wb')); print(json.dumps(info))
