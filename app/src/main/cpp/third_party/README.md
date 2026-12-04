# Bibliotecas de terceiros (v7.0 Estúdio)

| Pasta | Projeto | Versão (commit) | Licença |
|---|---|---|---|
| `tsf/` | [TinySoundFont](https://github.com/schellingb/TinySoundFont) — `tsf.h` | a3621a1 (nov/2026) | MIT (`tsf/LICENSE`) |
| `signalsmith-stretch/` | [Signalsmith Stretch](https://github.com/Signalsmith-Audio/signalsmith-stretch) | 1.3.2 / 88061fd | MIT (`signalsmith-stretch/LICENSE.txt`) |
| `signalsmith-linear/` | [Signalsmith Linear](https://github.com/Signalsmith-Audio/linear) — só `fft.h` e `stft.h` | 7bb1c8f | MIT (`signalsmith-linear/LICENSE.txt`) |

SoundFont padrão do sintetizador: `app/src/main/assets/soundfonts/sonivox.sf2` (SONiVOX EAS, Apache-2.0 —
ver `SONIVOX_LICENSE.txt`), a mesma usada pelo alphaTab.

Os headers entram como `SYSTEM` no CMake: avisos de código de terceiros não aparecem no build do app.
