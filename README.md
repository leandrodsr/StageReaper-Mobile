# StageReaper-Mobile

App Android de palco e estudo (Kotlin/Jetpack Compose + motor C++ Oboe) para o Galaxy S25 e afins (`arm64-v8a`).

## Versões
- A versão fica em um só lugar: `stagereaper.versionName` em `gradle.properties`. O Gradle gera `versionName`,
  `versionCode` (maior×100 + menor) e `BuildConfig.VERSION_NAME`, que o Perfil ("Versão Instalada") e o botão
  "Verificar" usam.
- **X.0** (ex.: v7.0, v8.0) só para marcos finais testados e aprovados. Rodadas de correção e calibragem usam
  .1, .2, .3… (atual: **v6.4**).
- Publicação: workflow **Publicar versão do app (Release)** (`release.yml`) gera a tag `V<versão>` com o APK
  do mesmo build. Versões X.0 exigem `marco_final`; Release já existente só é substituído com `sobrescrever`.

## Modelos e SoundFonts (0 MB no Git)
Tudo baixado sob demanda dos Releases do GitHub, com SHA-256 verificado:
`models-v1` (HTDemucs 4/6 stems), `models-v2` (Beat This!), `models-v3` (ADTOF — bateria, CC BY-NC-SA 4.0),
`models-v4` (PESTO — voz/melodia, LGPL-3.0), `models-v5` (MuScriptor small/medium/large — CC BY-NC 4.0),
`soundfonts-v1` (FluidR3 GM, GeneralUser GS), `soundfonts-v2` (MuseScore General — MIT, FatBoy 0.786 — CC BY-SA 3.0).

## Token dos Releases
O app usa o Token digitado em Perfil → Atualizações; se o campo estiver vazio, usa o Token de leitura embutido no
build (`BuildConfig.GITHUB_RELEASE_TOKEN`, do segredo `RELEASE_READ_TOKEN`). Use um token *fine-grained* só de
leitura de conteúdo deste repositório: qualquer pessoa com o APK consegue extraí-lo.

## Perfis de desempenho
Leve (< 6 GB de RAM), Equilibrado (6–8 GB) e Estúdio HD (> 8 GB), detectados na primeira abertura e trocáveis no
Perfil, no selo do aparelho, no Transcrever e no Mixer. Detalhes e medições em `CRONOGRAMA_V7_ESTUDIO.md`.

## Monitor de hardware (v6.3; faixa própria e arrastável na v6.4)
Chave **Monitor de Hardware (HUD)** no Perfil. Ligado, uma cápsula numa faixa fina abaixo da barra superior (segure e
arraste para soltá-la na tela; toque duplo devolve à faixa) mostra a cada 1,5 s a RAM real do processo
(RSS de `/proc/self/statm`, inclui Oboe e ONNX Runtime), a RAM do aparelho (`ActivityManager.MemoryInfo`), a CPU do
app (delta de `/proc/self/stat` ÷ núcleos) e a temperatura da bateria; vermelha acima de 85%. Desligado, nada é lido.

## Calibragem v6.3 (transcrição)
Trava de oitava do BPM da grade neural (±15% do `.beatmap` v5), velocity real da bateria pelo pico RMS de cada golpe
(45–127), MuScriptor com Skip Silence (−45 dB), teto de 4 threads, Cancelar dentro do bloco e pista vazia caindo para o
motor embutido. Diagnóstico nos 3 recortes de 20 s e o que foi descartado em `CRONOGRAMA_V7_ESTUDIO.md`.

## Calibragem v6.4 (solos, voz, cifra)
- **Guitarra (Estúdio HD):** 2ª passada do MuScriptor só no stem de guitarra do HTDemucs 6s (solo com gabarito F1
  0,361 → 0,541; notas longas deixam de picotar) e **bends/vibrato** pelo PESTO como efeitos nativos na TAB.
- **Voz (Estúdio HD):** PESTO no stem de voz por padrão (o MuScriptor medium não ouviu voz a cappella).
- **Cifra estilo Cifra Club:** acordes sobre a letra do Setlist, acorde atual destacado e rolagem pelo playhead;
  harmonia estabilizada por meio-compasso e pelo baixo transcrito.
- **SoundFonts v2** no Mixer: MuseScore General (MIT) e FatBoy (CC BY-SA 3.0), publicados por `publish-assets.yml`.
- Relatório completo (antes × depois, descartes e por quê) em `CRONOGRAMA_V7_ESTUDIO.md`.
