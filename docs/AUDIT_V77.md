# Auditoria técnica — fechamento da V7.7 (24/12/2026)

> Levantamento **somente leitura** feito depois da v7.7.4b (`fc03ceb`, Run `51641763970`, APK `17790179953`).
> Os itens marcados como *inferência* não foram medidos no aparelho.
>
> **Notas de 25/12/2026:** depois desta auditoria, a tag e a Release `V7.7` foram publicadas (24/12/2026, `2e117a2`), e o APK
> publicado foi medido. As correções aparecem como notas datadas; o texto original foi preservado. Plano vigente:
> `CRONOGRAMA_V7_ESTUDIO.md`.

## 1. Documentação e tags

- Cronograma: `CRONOGRAMA_V7_ESTUDIO.md` (raiz). Manual: `MANUAL_STAGEREAPER.md` (raiz) + manual embutido
  `app/src/main/java/com/stagereaper/console/StageManualScreen.kt` (a alinhar na v7.8). `docs/` e `CLAUDE.md`
  criados nesta rodada.
- Tags no remoto: `V.06`, `V3.0-atual`, `V4.0.AudioFinal`, `V5.0.video`, `V6.1`…`V6.8`, `V7.0`…`V7.4`,
  `models-v1`…`models-v7`, `models-v5-test`, `models-test-transkun`, `soundfonts-v1`, `soundfonts-v2`,
  `v1.0-estavel`, `v2.0-atual`. **`V7.5` não existe** (o commit `8054799` é alcançável: é o pai do merge `5724cd1`).
  - **Nota (25/12/2026):** a `V7.7` já existe, em `2e117a2`, com Release. A `V7.5` segue sem tag, por decisão: concluída,
    sem Release própria.
- Convenção: `V` maiúsculo + `X.Y` (o `release.yml` gera `V<stagereaper.versionName>`); assets em `models-vN` /
  `soundfonts-vN`.

## 2. O que está no limite

### Dex-guard (agora / teto de trabalho / baseline do CI)
| Método | Agora | Teto de trabalho | Baseline | Folga (de trabalho) |
|---|---|---|---|---|
| StageReaperApp | 239/15102 | 241/15173 | 241/15185 | 2 reg / 71 insns |
| PalcoTab | 146/2955 | 157/3131 | 157/4670 | 11 / 176 |
| VideoTabScreen | 171/9713 | 171/9713 | 171/9713 | **0 / 0** |
| StudioTranscribeDialog$3$1 | 129/7948 | 129/7948 | 130/7954 | 0 (6 insns até o baseline) |
| StudioTranscriber$run$2 | 73/11762 | 73/11762 | 86/12586 | **0 / 0** |
| Dívida | 27/27 | — | — | — |

Fatiamento, do menor para o maior risco:
1. `VideoTabScreen`: diálogos e cartões em funções próprias (UI pura).
2. `StageReaperApp`: loop de status (`MainActivity.kt:2101-2131`) e o bloco da MediaSession num `StageTransportPoller`.
3. Lambdas da dívida do Setlist (`SetlistTab$setlistHeader$1`) e do Gravar.
4. `run$2`: só junto com uma mudança de motor (toca na transcrição).

### Polling, calor e lifecycle
- **Loop de status de 40 ms** (`MainActivity.kt:2101`): cerca de 16 chamadas JNI a cada 40 ms, sempre — parado e em
  segundo plano (`delay()` não pausa com o lifecycle). É o único gasto contínuo em repouso. Os 41 °C no S25 com
  ~38 °C ambiente são basicamente o ambiente; o loop soma pouco, mas o dia inteiro (*inferência*).
- O resto pausa direito: pulso da onda (só tocando), progresso do Mapa (só escaneando), `MetronomePerf` (só com o
  Click tocando), alphaTab (cache liberado em `onTrimMemory`).
- `SpotifyEmbedPlayer` (`StageSetlistReference.kt:284`): `onRelease` faz `destroy()`, sem leak. Com o card aberto
  por padrão (v7.7.4), a WebView fica viva enquanto a aba Setlist estiver na tela.
- Código morto: imports sem uso (FlowRow etc.) e `CapsuleSpec.MINI_FIRE_MIN_DP` (sem uso desde o mini player novo).

## 3. Riscos (P0 / P1 / P2)

Nenhum P0 encontrado.

- **P1 — loop de 40 ms sem lifecycle** (`MainActivity.kt:2101`): bateria em segundo plano e recomposição da raiz
  25×/s tocando. Plano v7.8: `repeatOnLifecycle(STARTED)` + ~4 Hz parado + `StageTransportPoller`, garantindo que a
  MediaSession continue recebendo play/pausa/seek/fim de faixa com a tela bloqueada.
  - **Nota (25/12/2026):** `repeatOnLifecycle(STARTED)` sozinho congelaria a tela de bloqueio, porque a MediaSession é
    publicada de dentro do Compose (`MainActivity.kt:1923`). O plano aprovado é o poller independente da UI (v7.8a-1).
- **P1 — buffer fixo de 2 bursts** (`AudioEngine.cpp:550`, `setBufferSizeInFrames(framesPerBurst * 2)`): hipótese
  principal dos engasgos do Click (a confirmar pelo `MetronomePerf`). O callback de saída não tem lock nem alocação.
  - `LatencyTuner` só **aumenta** o buffer em xrun; a monitoração IN → OUT soma esse buffer: no alto-falante do S25
    e por USB cada burst a mais custa ~2–4 ms; no Bluetooth A2DP a latência do rádio (150–250 ms) já domina
    (*inferência pela API do Oboe*).
  - Estratégia: teto de 4 bursts, travado em 2 quando a monitoração estiver ligada no alto-falante/USB, + aviso
    "Saída Bluetooth: atraso alto" no Palco.
- **P2 — SoundFont grande** (`StudioNativeBridge.kt:28-48`, `ensureReady`): runtime + SoundFont numa chamada só;
  stems, ganho e tom esperam por ela. Separar `ensureRuntime()` (cedo) e `ensureSoundFont()` (no 1º SYNTH/MISTO),
  pacotes grandes (FluidR3/GeneralUser) em segundo plano com o padrão de 1,3 MB como reserva.
- **P2 — Click da tela de bloqueio** (`StageMediaSessionHelper.kt`, `Effect.TOGGLE_CLICK`): liga só o Click no
  motor, sem o Sync Link; com VS + Sync Link difere do botão do app. Validar no S25.
- **P2 — `►|`** usa `band.songs` (ordem da banda), não a ordem filtrada/buscada da tela.
- **P2 — warnings de API obsoleta com `-Werror`**: `TRIM_MEMORY_RUNNING_*` já quebrou o build (`f3f36c8`); revisar
  ao subir `targetSdk`.
- **Afinador** (`StageMixerToolsScreen.kt:631`): corrigido na v7.7.4b; conferência rápida em paisagem fica como
  pendência.
  - **Nota (25/12/2026):** Afinador deitado conferido pelo usuário no S25; pendência encerrada.
- **A Vila em Personalizado**: pendente **não-bloqueante** — teste físico adiado por calor ambiente (~38 °C);
  obrigatório antes do A/B do `onnxruntime` na v7.8. **Não está validado.**
- Sem achado: backup ZIP (`ScoreStorage.kt:314` recusa caminhos inseguros), Undo do Estúdio com limite
  (`StudioTabModel.kt:597`), rotação (`rememberSaveable`/objetos de estado), `onTrimMemory` (MuScriptor + cache da
  partitura).

## 4. v7.8 — `onnxruntime-android` e `alphaTab`

- Hoje: `abiFilters = arm64-v8a` (`app/build.gradle.kts:37`), `minSdk 29`, `targetSdk 34`, `compileSdk 35`,
  `onnxruntime-android:1.22.0` (`app/build.gradle.kts:183`), `alphaTab:1.8.4` (`app/build.gradle.kts:171`).
- Aceleradores (`StudioOnnx.kt:293-303`): CPU por padrão, XNNPACK no modo automático, NNAPI FP16 opcional.
  Modelos exportados com opset 17 (`tools/transcribe-lab/export_*.py`); o MuScriptor usa ops `com.microsoft`.
- **Plano A/B: `1.22.0` vs `1.32.0`** (release estável fixa, nunca *nightly* `1.33.dev…`), com a versão numa
  propriedade do Gradle. Comparar em *A Vila* e *Abandoned*: tokens, F1, tempo, grade (ms), ops `com.microsoft` e
  tamanho do APK. Revisar threads do XNNPACK em `StudioOnnx.kt` (`intra_op_num_threads = 1` no ORT, *spinning*
  desligado, threads no XNNPACK). **NNAPI** (obsoleto no Android 15) e **QNN** (`onnxruntime-android-qnn`) ficam
  fora desta rodada. *A Vila* em Personalizado precisa estar validada antes.
  - **Nota (25/12/2026):** plano alterado para **`1.22.0` vs `1.23.2`**. A `1.32.0` ficou de fora: +18,1 MB e, da `1.29.0`
    em diante, telemetria da Microsoft ligada por padrão e lib carregada no boot. As threads do XNNPACK já tinham sido
    ajustadas na V7.5.
- **Páginas de 16 KB**: o `app/src/main/cpp/CMakeLists.txt` não tem `max-page-size=16384`; a
  `libonnxruntime4j_jni.so` da 1.22.0 também precisa conferência. O S25 usa páginas de 4 KB (não quebra hoje), mas
  o Play passa a exigir 16 KB em 01/02/2027. Validar com `zipalign -c -P 16 -v 4` + `readelf`.
  - **Correção (25/12/2026), medida nos segmentos LOAD do APK V7.7 publicado:** as libs do `onnxruntime` 1.22.0, inclusive
    a `libonnxruntime4j_jni.so`, **já estão em 16 KB**. As que falham (4 KB) são quatro: `libstagereaper_audio.so`,
    `liboboe.so` (Oboe 1.8.1), `libalphaskiajni.so` (alphaTab 1.8.4) e `libimage_processing_util_jni.so` (CameraX 1.3.4).
    A flag no CMake resolve só a primeira.
- **alphaTab 1.9**: o build já contorna o `androidx.core 1.17` (`app/build.gradle.kts:172`, exige `compileSdk 36`).
  Risco médio no layout e no cursor sincronizado; mesmo método A/B (render dos `.gp` de referência).

## 5. Editor de partituras no Estúdio

- Hoje: a partitura fica como bytes GP por música (`ScoreStorage`); a IA gera o Score pelo `TxScoreBuilder`
  (`StudioTranscriber.kt:1554`); editar = `StudioEditor.edit(bytes){ op }` (relê, aplica, exporta GP, pilha de
  Undo/Redo com limite); a `AlphaTabView` (1.8.4) só renderiza.
- MVP realista (v7.8.5): grade por compasso com cursor (tocar na nota, ↑↓ altura, figura, pausa), copiar/colar
  compasso ou riff, trocar cifra, nova pista vazia, "Original da IA" em arquivo separado e imutável + "Restaurar".
- Não vale tentar: arrasto livre na partitura, ligaduras, tuplets complexos, multivoz.
- Estrutura: módulo `StudioScoreEditor*` com estado próprio e operações puras testáveis na JVM, em funções pequenas
  (não cresce o `StudioTab` nem o diálogo de transcrição).

## 6. UI, XR12 e Amazfit

- Vale a pena: divisores sutis no Mixer e no Estúdio e animações só de GPU (`graphicsLayer` alpha/escala) em troca de
  estado (LED do Click, "AFINADO", seleção). Evitar blur, sombras grandes e loops infinitos fora de foco.
- **XR12**: hoje só o rótulo (`StageRegistry.kt:82`), nenhum OSC. Caminho: `StageOscClient` com `DatagramSocket` numa
  thread própria, filas sem lock, `/xremote` a cada 9 s, começar só lendo meter e mute; nunca do callback de áudio.
- **Amazfit**: a MediaSession da v7.7.4 já cobre play/pausa e próxima no controle de música do relógio. Um app
  Zepp OS por Bluetooth só se justifica para BPM/compasso no pulso (projeto separado).

## 7. Recomendações

1. Loop de status com lifecycle e frequência adaptativa.
2. "Modo show": trava de toque nos botões destrutivos e tela acesa só no Palco.
3. Buffer com teto guiado pelo `MetronomePerf` + aviso de saída Bluetooth.
4. Separar runtime e SoundFont no Estúdio.
5. Fatiar o `StageReaperApp` em funções de estado para recuperar folga.
6. Teste de orçamento de altura em 3 telas (S25, tablet, dobrável).
7. Exportar o setlist em PDF/texto de palco.
