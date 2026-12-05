"""Gera MuScriptorAssets.kt a partir dos assets do Release models-v5 (tamanho + SHA-256 do próprio GitHub)."""
import json, subprocess, sys
rel = json.loads(subprocess.check_output(['gh', 'api', 'repos/leandrodsr/stagereaper-mobile/releases/tags/models-v5']))
SUF = ('cond.onnx', 'lm.onnx', 'lm.onnx.data', 'emb.f16', 'muscriptor.json')
out = ['package com.stagereaper.console', '', '/** Gerado por tools/transcribe-lab/muscriptor/gen_assets.py a partir do Release models-v5. */', 'object MuScriptorAssets {']
for size in ('small', 'medium', 'large'):
    rows = []
    for suf in SUF:
        a = next((a for a in rel['assets'] if a['name'] == f'muscriptor_{size}_{suf}'), None)
        if a: rows.append(f'        StudioMuScriptorStore.Asset("{suf}", {a["size"]}L, "{a["digest"].split(":")[1]}")')
    body = ',\n'.join(rows) if len(rows) == len(SUF) else ''
    out.append(f'    val {size.upper()}: List<StudioMuScriptorStore.Asset> = ' + (f'listOf(\n{body}\n    )' if body else 'emptyList()'))
out.append('}')
open(sys.argv[1], 'w').write('\n'.join(out) + '\n'); print('\n'.join(out))
