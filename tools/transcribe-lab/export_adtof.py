"""Exporta o ADTOF Frame_RNN (porte PyTorch de xavriley/ADTOF-pytorch) para ONNX e grava vetores de paridade.

Pesos derivados do ADTOF (Zehren et al.) — licença CC BY-NC-SA 4.0 (uso não comercial, mesma licença)."""
import json, sys, hashlib, numpy as np, torch
from adtof_pytorch.model import create_frame_rnn_model, calculate_n_bins
from adtof_pytorch import get_default_weights_path
from adtof_pytorch.audio import create_adtof_processor

out = sys.argv[1]
n_bins = calculate_n_bins()
model = create_frame_rnn_model(n_bins)
state = torch.load(get_default_weights_path(), map_location='cpu')
model.load_state_dict(state.get('model_state_dict', state) if isinstance(state, dict) else state)
model.eval()
x = torch.randn(1, 400, n_bins, 1)
torch.onnx.export(model, x, f'{out}/adtof_frame_rnn.onnx', opset_version=17, input_names=['spec'], output_names=['act'],
                  dynamic_axes={'spec': {1: 'frames'}, 'act': {1: 'frames'}})
proc = create_adtof_processor()
spec = proc.process_audio(sys.argv[2])
with torch.no_grad():
    act = model(torch.from_numpy(spec)[None]).numpy()[0]
np.savez_compressed(f'{out}/adtof_parity.npz', spec=spec[:, :, 0], act=act, filterbank=proc.filterbank)
info = dict(n_bins=int(n_bins), labels=[35, 38, 47, 42, 49], thresholds=[0.22, 0.24, 0.32, 0.22, 0.30], fps=100, sample_rate=44100,
            frame_size=2048, sha256=hashlib.sha256(open(f'{out}/adtof_frame_rnn.onnx', 'rb').read()).hexdigest())
json.dump(info, open(f'{out}/adtof_info.json', 'w'), indent=1)
print(json.dumps(info))
