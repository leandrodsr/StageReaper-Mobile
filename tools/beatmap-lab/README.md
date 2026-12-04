# beatmap-lab — bancada do detector de BPM/Tempo 1 e do motor de áudio (host)

Ferramentas da Etapa 4 para calibrar e auditar o `SmartBeatFlywheel` e o `AudioEngine` fora do celular.
**Os arquivos de áudio nunca entram no repositório** (`.gitignore` bloqueia mp3/wav/pcm).

```bash
./run_all.sh "Dragon Ring - Hell for the life.mp3" "1-04 Spring Yard Zone.mp3" "Torre da Paineira.mp3"
```

| Arquivo | O que faz |
|---|---|
| `synth_suite.cpp` | Cenários sintéticos com gabarito exato (103,4 / 155,1 / 3/4 / mapa variável / só ruído / 4/4→3/4 / 100→124 / pré-roll / anacruse / 6/8 / metal / violão sem bateria 96 (anti-2×) / ao vivo 116→132→122 com jitter humano). |
| `run_real.cpp` | PCM s16le 48 kHz → mono (igual ao `AudioEngine::analyzeVsBeatMap`) → `analyzeVsPcm`; imprime BPM, Tempo 1, candidatos, deriva, travamento de fase. `DUMP=arquivo` salva as batidas. |
| `drift.py` | Mede, a cada 8 s, quantos ms a grade publicada está fora dos ataques reais (mediana, p90, máx.). |
| `downbeat.py` | Gabarito independente do Tempo 1 (grave + troca harmônica por croma + prato), por fase do compasso. |
| `analyze.py` / `salience.py` | Energia por banda (40–150 Hz, 250 Hz–1,5 kHz, 3–8 kHz), ataque inicial e disputa 0,5×/1×/1,5×/2× no tempograma. |
| `engine_sim.cpp` + `stub/oboe/Oboe.h` | Motor completo com Oboe simulado: Click × VS, Count-In, 6/8 em colcheias, gravação pela saída (A0) e pela entrada com latência USB e deriva de relógio, banda ao vivo com deriva de andamento. |
| `engine_stress.cpp` | Callbacks de saída/entrada em threads próprias × API da UI (troca de dispositivo, REC, import/export de mapa, Count-In…) para ASan/UBSan e TSan (`tsan.supp` só silencia o stub do Oboe). |

Resultado de referência (Etapa 4): ver a descrição do PR #4.
