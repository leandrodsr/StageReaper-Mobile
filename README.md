# StageReaper-Mobile

App Android de palco e estudo (Kotlin/Jetpack Compose + motor C++ Oboe) para o Galaxy S25 e afins (`arm64-v8a`).

**Versão atual: [V7.8.1](https://github.com/leandrodsr/StageReaper-Mobile/releases/tag/V7.8.1)** (`versionCode` 70801), publicada em 31/12/2026 na `main` em
`35c95ef` e validada no Galaxy S25. Leva ao público o Passo 6 (`7.8b-2`, C++: fim natural, Fade ao pausar e `Carregar próxima`).
Versões anteriores, mantidas como fallback: [V7.8](https://github.com/leandrodsr/StageReaper-Mobile/releases/tag/V7.8) e
[V7.7](https://github.com/leandrodsr/StageReaper-Mobile/releases/tag/V7.7).
Na `main`, depois da V7.8.1 e ainda sem Release: Passo 8 (`7.8b-4`), com páginas de 16 KB e `targetSdk 36`, validado no Galaxy S25.
Próximo portão: PR de polimento de paisagem/UI (`v7.8c-ui`).

| Documento | Para quê |
|---|---|
| [`CRONOGRAMA_V7_ESTUDIO.md`](CRONOGRAMA_V7_ESTUDIO.md) | Semáforo atual, tabela oficial de versões, pendências, roadmap e decisões |
| [`MANUAL_STAGEREAPER.md`](MANUAL_STAGEREAPER.md) | Manual do usuário (também vai dentro do APK) |
| [`docs/VALIDACOES_V7_8.md`](docs/VALIDACOES_V7_8.md) | Diário da v7.8: acertos, erros, testes pendentes e próximo portão |
| [`docs/AUDIT_LATENCIA_V78B2.md`](docs/AUDIT_LATENCIA_V78B2.md) | Auditoria da latência de saída e o log que falta coletar |
| [`docs/RELEASE_V781.md`](docs/RELEASE_V781.md) | Notas da V7.8.1 |
| [`docs/RELEASE_V78.md`](docs/RELEASE_V78.md) | Notas da V7.8 |
| [`docs/RELEASE_V77.md`](docs/RELEASE_V77.md) | Notas da V7.7 |
| [`docs/AUDIT_V77.md`](docs/AUDIT_V77.md) | Auditoria técnica de fechamento da V7.7 |
| [`docs/HISTORICO_V7_0_A_V7_6.md`](docs/HISTORICO_V7_0_A_V7_6.md) | Histórico literal: rodadas, bancadas, medições e descartes |
| [`CLAUDE.md`](CLAUDE.md) | Regras permanentes do projeto |

## Recursos
- **Palco:** Cockpit, Letra, Loops, Mapa e VS, com mini player, Click e contagem no mesmo relógio do áudio.
- **Mixer:** volumes, rotas L/R e banco de SoundFonts.
- **Setlist:** músicas por banda, busca e referência do Spotify (`Só sel. | Prévia | App`). O vínculo Setlist ↔ VS é
  sempre **manual**.
- **Afinador:** cromático, por cordas e bateria.
- **Gravar e Vídeo:** gravação WAV e MP4 com sincronia de áudio e vídeo.
- **Estúdio (offline):** partitura/TAB, cifra e letra sincronizadas, edição por toque, sintetizador `.sf2`, mixer de
  stems, ferramentas de estudo, importação Guitar Pro/MIDI/MusicXML e transcrição do VS no próprio aparelho.
- **Tela de bloqueio e relógio:** `|◄`, `▶/❚❚`, `►|`, Click e Parar pela MediaSession.
- **`|◄` voltar ao início:** a mesma regra em todos os players. Tocando, volta a 0:00 e continua; parado, só posiciona;
  durante a contagem (pré-roll), não faz nada.
- **Backup `.ZIP`** do setlist e dos projetos do Estúdio.

## Arquitetura
- UI em Kotlin/Jetpack Compose. Motor nativo C++ (Oboe, 48 kHz float) para VS, Click, entrada, gravação e sintetizador
  do Estúdio (TinySoundFont).
- ONNX Runtime `1.22.0` (CPU/XNNPACK, NNAPI opcional) para separação de stems e transcrição.
- alphaTab `1.8.4` (view nativa, sem WebView) para partitura e TAB, com `alphaSkia-android` `3.5.147`.
- Oboe `1.9.3`. Vídeo com Camera2.
- `minSdk 29`, `targetSdk 36`, `compileSdk 36`, só `arm64-v8a`. As 6 bibliotecas nativas usam páginas de 16 KB, conferidas no CI.
- **Perfis de desempenho:** Leve (< 6 GB de RAM), Equilibrado (6–8 GB) e Estúdio HD (> 8 GB), detectados na primeira
  abertura e trocáveis no Perfil.
- **Diagnóstico no logcat:** `MetronomePerf` (Click tocando) e `AlphaTabPerf` (carga da partitura). O Perfil também tem
  um monitor de hardware (HUD) opcional.

## Build e testes
- O build oficial é o workflow [`build.yml`](.github/workflows/build.yml), a cada push na `main` ou por disparo manual
  numa branch. Ele compila, roda os testes e o dex-guard e publica o artefato `StageReaper-S25-APK`, que dura 2 dias.
- O repositório não traz o Gradle Wrapper. Para compilar localmente (JDK 17, NDK e CMake instalados), siga os mesmos passos
  do CI: `gradle wrapper --gradle-version 8.13` e depois `./gradlew assembleDebug testDebugUnitTest`.
- Fechamento da V7.7: 406 testes JVM e 14 nativos verdes. Fechamento da V7.8: 542 JVM e 14 nativos. V7.8.1: 571 JVM
  e 17 nativos. Passo 8: 576 JVM e 17 nativos.
- **Dex-guard** (`tools/ci/dex_guard.py` e `tools/ci/dex_baseline.txt`): todo método com até 120 registradores e 3500
  instruções, salvo a dívida congelada de 27 métodos, que não pode crescer. Os tetos de trabalho estão no `CLAUDE.md`.

## Versões e publicação
- A versão fica em um só lugar: `stagereaper.versionName` em `gradle.properties`. O Gradle gera `versionName`,
  `versionCode` e `BuildConfig.VERSION_NAME`.
- `versionCode` = maior × 10000 + menor × 100 + patch (7.8.1 = 70801, 7.9 = 70900). Aceita `X.Y` (patch 0) e `X.Y.Z`, com menor e
  patch de 0 a 99. Até a V7.8 era maior × 100 + menor (708).
- **X.0** só para marcos finais aprovados; as demais rodadas usam .1, .2, .3… e `X.Y.Z` para um ponto de retorno entre elas. Rodadas internas não viram tag.
- O workflow [`release.yml`](.github/workflows/release.yml) cria a tag `V<versão>` e anexa o APK do mesmo build. Versões
  X.0 exigem `marco_final`; um Release existente só é substituído com `sobrescrever`.

## Modelos e SoundFonts (0 MB no Git)
Tudo é baixado sob demanda dos [Releases](https://github.com/leandrodsr/StageReaper-Mobile/releases), com SHA-256
verificado:

| Release | Conteúdo | Licença |
|---|---|---|
| `models-v1` | HTDemucs 4/6 stems | ver o Release |
| `models-v2` | Beat This! | ver o Release |
| `models-v3` | ADTOF (bateria) | CC BY-NC-SA 4.0 |
| `models-v4` | PESTO (voz/melodia) | LGPL-3.0 |
| `models-v5` | MuScriptor small/medium/large | CC BY-NC 4.0 |
| `models-v6` | Transkun V2 (piano) | MIT |
| `models-v7` | RMVPE Pro FP16 (voz isolada) | MIT |
| `soundfonts-v1` | FluidR3 GM, GeneralUser GS | ver o Release |
| `soundfonts-v2` | MuseScore General, FatBoy 0.786 | MIT, CC BY-SA 3.0 |

## Token dos Releases
O app usa o Token digitado em Perfil → Atualizações; se o campo estiver vazio, usa o Token de leitura embutido no
build (`BuildConfig.GITHUB_RELEASE_TOKEN`, do segredo `RELEASE_READ_TOKEN`). Use um token *fine-grained* só de
leitura de conteúdo deste repositório: qualquer pessoa com o APK consegue extraí-lo.
