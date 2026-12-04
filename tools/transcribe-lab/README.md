# transcribe-lab — bancada da Etapa 7.4 (transcrição offline)

Mesma ideia do `beatmap-lab`: o núcleo C++ do app (`app/src/main/cpp/StudioTranscribe.cpp`) é compilado no
host como biblioteca compartilhada e chamado do Python por `ctypes` — o que a bancada mede é exatamente o que
roda no Galaxy S25. **Áudios, partituras de teste e modelos nunca entram no repositório** (`.gitignore`).

```bash
mkdir -p build
g++ -O2 -std=c++17 -fPIC -shared -I../../app/src/main/cpp capi.cpp ../../app/src/main/cpp/StudioTranscribe.cpp -o build/libtx.so
BP_MODEL=/caminho/nmp.onnx python3 -I seu_script.py   # usa txlib.py e bp.py
```

| Arquivo | O que faz |
|---|---|
| `capi.cpp` | Ponte C (sem JNI) para o núcleo: Basic Pitch → notas, cifras por batida, bateria, alinhamento, reamostragem, STFT/iSTFT e `DemucsJob`. |
| `txlib.py` | Wrapper `ctypes` da `libtx.so`. |
| `bp.py` | Basic Pitch em Python (onnxruntime) + pós-processamento de referência (cópia fiel do `note_creation.py`). |
| `export_models.py` | Usado pelo workflow **Modelos do Estúdio**: exporta HTDemucs 4/6 stems para ONNX, empacota (INT8/FP16), mede paridade PyTorch × ONNX pela cadeia C++ do app e SDR nas prévias do MUSDB18. |

## Resultados de referência (04/12/2026, VS "Creatures of the Night" + `.gp3`)

* **Pós-processamento C++ × Python:** 100% dos inícios de nota iguais (±1 ms), 17× mais rápido (0,04 s × 0,68 s).
* **Basic Pitch:** 4 min de áudio em 2,8 s (2 threads x86); saída 21 mil quadros × 88 teclas.
* **Stem limpo (guitarra sintetizada a partir do `.gp3` na grade do `.beatmap`):** F1 0,97 (altura e semicolcheia
  exatas) com nota mínima adaptada ao andamento (0,6 × semicolcheia); com o padrão do Basic Pitch (11 quadros) cai
  para 0,87 porque as semicolcheias a 121 BPM duram 10,6 quadros.
* **Mixagem completa (VS):** F1 de notas 0,28–0,33 (voz, baixo e solo vazam como notas extras; as palhetadas
  abafadas em semicolcheia viram uma nota longa). Fusão Mid+Side: +0,4 ponto; gating pelo Side: piora.
* **Cifras:** raiz certa em 68% das batidas na mixagem completa (55% sem Viterbi).
* **Bateria (stem sintético na grade real):** caixa F1 1,00, chimbal 0,98, bumbo 0,82; dentro da mixagem a caixa
  cai para ~0,5 (ataques de guitarra) — com stem separado volta aos valores do stem.
* **Demucs (STFT/iSTFT C++ × semântica do `torch.stft`):** erro relativo 1,6e-7; janela deslizante com
  "modelo identidade": 41,5 dB (ramo espectral, limitado pelo bin de Nyquist descartado pelo próprio Demucs) e
  85 dB (ramo temporal, limite dos 16 bits).
* **Separador neural (Release `models-v1`, mesma cadeia C++):** Rápido 60,8 MB e Estúdio HD 59,8 MB, SDR no
  MUSDB igual ao FP32; 4 min de música = 42 janelas, 135 s em 2 threads x86. Stem de guitarra do HD: F1 0,36 →
  0,40 com re-articulação por ataques (`onsetTimes`); bateria real: 95% das caixas a < 31 ms da semicolcheia.
