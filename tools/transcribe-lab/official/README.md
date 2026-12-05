# Bancada oficial pareada (v6.1)

Gabaritos reais enviados pelo usuário (fora do Git): `Creatures_Of_The_Night_1_Karaoke.mid` (bateria, baixo, guitarras,
melodia da voz) e `Sonic1_SpringYardZone.mid` (bateria, baixo, sax = melodia, sintetizadores = teclado; não há guitarra).
Cadeia idêntica à do app: VS → HTDemucs HD (stems 44,1/22,05 kHz) → transcrição → grade do `.beatmap` (com quiálteras).

| Arquivo | Papel |
|---|---|
| `smf.py` | Leitor SMF mínimo (sem dependências) |
| `align.py`, `dtw.c`, `dtwalign.py` | Referência → grade do VS. Spring: deslocamento fixo de −3 semínimas (pela bateria). Kiss: DTW (croma + bateria) por compasso — o karaokê tem 1 colcheia a menos no meio (−3 → −3,5) |
| `appbench.py` | Réplica do app 7.4.11 (perfis do Basic Pitch, re-articulação, ADTOF, quantização) e métricas |
| `final.py` | Tabela antes × depois por faixa |
| `drumcal.py` | Limiares do ADTOF por peça nos gabaritos reais |
| `f0.py`, `f0notes.py` | FCPE/PESTO (ONNX do Release `models-v4`) e decodificador f0 → notas |
| `hpss.py`, `hybrid.py`, `leak.py` | HPSS, variantes de baixo (trava de oitava, re-articulação) e portões de vazamento |
| `ram2.py` | Pico de RAM por etapa e por perfil |

Métricas: **nota** = posição na grade (±⅛ de semínima) + altura exata (bateria: peça); **ritmo** = só as posições;
**classe** = altura sem oitava. Peças empilhadas na mesma posição no MIDI (bumbo 35+36, chimbal 42+44) contam uma vez.
