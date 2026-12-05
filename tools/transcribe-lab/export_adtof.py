"""Exporta o ADTOF Frame_RNN (porte PyTorch de xavriley/ADTOF-pytorch) para ONNX e grava vetores de paridade.

Pesos derivados do ADTOF (Zehren et al.) — licença CC BY-NC-SA 4.0 (uso não comercial, mesma licença)."""
import json, sys, hashlib, numpy as np, torch
import os
os.environ['ADTOF_USE_KERAS_GRU'] = '0'  # nn.GRU padrão (mesma fórmula reset_after do Keras) -> operador GRU do ONNX
from adtof_pytorch.model import create_frame_rnn_model, calculate_n_bins
from adtof_pytorch import get_default_weights_path
from adtof_pytorch.audio import create_adtof_processor

out = sys.argv[1]
n_bins = calculate_n_bins()
model = create_frame_rnn_model(n_bins)
ckpt = torch.load(get_default_weights_path(), map_location='cpu')
weights = ckpt['model_weights'] if 'model_weights' in ckpt else ckpt
weights = {k: v for k, v in weights.items() if '.fw.' not in k and '.bw.' not in k}
model.load_state_dict(weights, strict=True)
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
# Paridade: GRU estilo Keras (referência do porte) x nn.GRU exportado x ONNX Runtime
import onnxruntime as ort
from adtof_pytorch.model import ADTOFFrameRNN
ref = ADTOFFrameRNN(n_bins=n_bins, use_keras_gru=True)
ref.load_state_dict(ckpt['model_weights'] if 'model_weights' in ckpt else ckpt, strict=False)
ref.eval()
with torch.no_grad():
    act_ref = ref(torch.from_numpy(spec)[None]).numpy()[0]
act_ort = ort.InferenceSession(f'{out}/adtof_frame_rnn.onnx').run(None, {'spec': spec[None]})[0][0]
print('max|keras-gru|', float(np.abs(act_ref - act).max()), 'max|ort-torch|', float(np.abs(act_ort - act).max()), 'frames', spec.shape[0], act.shape)
assert np.abs(act_ref - act).max() < 1e-3 and np.abs(act_ort - act).max() < 1e-3
