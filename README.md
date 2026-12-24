# StageReaper-Mobile

App Android de palco e estudo (Kotlin/Jetpack Compose + motor C++ Oboe) para o Galaxy S25 e afins (`arm64-v8a`).

## Estado atual (V7.7)
- **Arquitetura:** Kotlin/Jetpack Compose na UI; motor nativo C++ (Oboe, 48 kHz float) para VS, Click, entrada,
  gravação e sintetizador do Estúdio (TinySoundFont); ONNX Runtime `1.22.0` (CPU/XNNPACK, NNAPI opcional) para
  separação de stems e transcrição; alphaTab `1.8.4` (view nativa, sem WebView) para partitura/TAB. Só `arm64-v8a`.
- **Abas:** Palco (Cockpit · Letra · Loops · Mapa · VS + mini player), Mixer, Setlist, Afinador, Gravar, Vídeo,
  Estúdio, mais Perfil/Manual no cabeçalho.
- **`|◄` voltar ao início** (`StageTransportRestart.kt`, `TransportRestart.restartFromStart`): uma regra só em todos
  os players — tocando, volta a 0:00 / c. 1 e continua; parado, só posiciona; nada durante a contagem (pré-roll).
- **Setlist + Spotify:** bloco de referência aberto por padrão com o seletor **`Só sel. | Prévia | App`**
  (Só sel. = só seleciona; Prévia = mini player na faixa da música; App = Spotify externo só com link de faixa).
  O vínculo Setlist ↔ VS continua **manual**.
- **Tela de bloqueio / relógio:** `StageMediaSessionHelper.kt` publica título limpo, `170 BPM • Pronto`, duração
  real e os botões `|◄` · `▶/❚❚` · `►|` (próxima música, carregada parada) · **Click** · **Parar**.
- **Diagnóstico no logcat:** `MetronomePerf` (a cada 2 s com o Click tocando: xruns, burst, buffer, modos, rota de
  saída e tempo do callback) e `AlphaTabPerf` (marcos da carga da partitura).
- **Dex-guard** (`tools/ci/dex_guard.py` + `tools/ci/dex_baseline.txt`): todo método ≤ 120 registradores /
  3500 instruções, salvo a dívida congelada (27 métodos que não podem crescer). Os tetos de trabalho, mais rígidos
  que o baseline, estão no `CLAUDE.md`.
- **Testes e CI:** 406 testes JVM + 14 nativos; o workflow `build.yml` compila, roda os testes e o dex-guard e
  publica o artefato `StageReaper-S25-APK`. Release pelo `release.yml` (tag `V<versionName>`).
- **Regras do projeto:** `CLAUDE.md`. Última auditoria e notas: `docs/AUDIT_V77.md`, `docs/RELEASE_V77.md`.

## Versões
- A versão fica em um só lugar: `stagereaper.versionName` em `gradle.properties`. O Gradle gera `versionName`,
  `versionCode` (maior×100 + menor) e `BuildConfig.VERSION_NAME`, que o Perfil ("Versão Instalada") e o botão
  "Verificar" usam.
- **X.0** (ex.: v7.0, v8.0) só para marcos finais testados e aprovados. Rodadas de correção e calibragem usam
  .1, .2, .3… (atual: **V7.7** — fechada em 24/12/2026, validada no Galaxy S25; V7.5 = Palco reorganizado; v7.4 publicou a
  rodada v7.6.8 do Estúdio; último marco: v7.0). As rodadas internas
  (v7.6.x) não viram tag: a tag do Release segue sempre `V<versionName>` para o "Verificar" do app bater com o APK.
- Publicação: workflow **Publicar versão do app (Release)** (`release.yml`) gera a tag `V<versão>` com o APK
  do mesmo build. Versões X.0 exigem `marco_final`; Release já existente só é substituído com `sobrescrever`.

## Modelos e SoundFonts (0 MB no Git)
Tudo baixado sob demanda dos Releases do GitHub, com SHA-256 verificado:
`models-v1` (HTDemucs 4/6 stems), `models-v2` (Beat This!), `models-v3` (ADTOF — bateria, CC BY-NC-SA 4.0),
`models-v4` (PESTO — voz/melodia, LGPL-3.0), `models-v5` (MuScriptor small/medium/large — CC BY-NC 4.0),
`models-v6` (Transkun V2 — piano, MIT), `models-v7` (RMVPE Pro FP16 — voz isolada, MIT), `soundfonts-v1` (FluidR3 GM, GeneralUser GS), `soundfonts-v2` (MuseScore General — MIT, FatBoy 0.786 — CC BY-SA 3.0).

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
(45–127), MuScriptor com Skip Silence (−45 dB), teto de 4 threads (calibrado 4/6/8 na v6.8), Cancelar dentro do bloco e pista vazia caindo para o
motor embutido. Diagnóstico nos 3 recortes de 20 s e o que foi descartado em `CRONOGRAMA_V7_ESTUDIO.md`.

## Calibragem v6.4 (solos, voz, cifra)
- *(Bends/vibrato pelo PESTO foram desligados na v6.7: na guitarra distorcida marcavam bends falsos em notas certas.)*
- *(A 2ª passada da guitarra no stem e a voz no PESTO do Estúdio HD foram revertidas na v6.5 — ver abaixo.)*
- **Cifra estilo Cifra Club:** acordes sobre a letra do Setlist, acorde atual destacado e rolagem pelo playhead;
  harmonia estabilizada por meio-compasso e pelo baixo transcrito.
- **SoundFonts v2** no Mixer: MuseScore General (MIT) e FatBoy (CC BY-SA 3.0), publicados por `publish-assets.yml`.
- Relatório completo (antes × depois, descartes e por quê) em `CRONOGRAMA_V7_ESTUDIO.md`.

## Auditoria v6.5 (gabaritos `.mid` do Kiss e do Spring, músicas inteiras)
- **Regressão da v6.4 corrigida:** a 2ª passada da guitarra no stem derrubava a guitarra do Kiss de F1 0,852 para
  0,307 (ritmo 0,951 → 0,493). Guitarra e voz voltam ao MuScriptor no VS completo, como na v6.3; baixo (0,891) e
  bateria (0,856) seguem iguais.
- **Transcrição em segundo plano** (ForegroundService `dataSync`, notificação com progresso e Cancelar).
- **Transkun V2** opcional no Teclado para piano (Estúdio HD): F1 0,913 × 0,540 do Basic Pitch num piano com gabarito.
- **Cifra** presa aos compassos do `.beatmap` e controles em duas linhas no modo retrato.
- Chimbal mais sensível e divisão Guitarra Base/Solo foram medidos e descartados.

## v6.6 — sincronia e notas do arquivo final
- **Grade única de verdade:** toda transcrição grava a grade em que as notas foram quantizadas (`grid.json`); cursor,
  sync points e synth seguem essa grade mesmo com `.beatmap` não confiável ou ausente (antes: 1 compasso de atraso e
  deriva — baixo do Kiss 0,336 → 0,913).
- **TAB na afinação certa:** Drop D / Drop C / baixo de 5 cordas pela nota mais grave; acordes com nota fora do braço
  não perdem as outras notas (guitarra do Kiss: 1.653 → 1.718 notas, baixo do Spring 0,725 → 0,793).
- **Durações:** pausa absorvida só até 1 semicolcheia (melodia com duração certa 0,725 → 0,922).
- **Teste da cadeia inteira no CI** (`TranscriptionChainTest`) contra os gabaritos `.mid`. Tabela v6.2 × v6.3 × v6.5 ×
  v6.6 e descartes em `CRONOGRAMA_V7_ESTUDIO.md`.

## v6.7 — notas e figuras rítmicas
- **Compasso no lugar:** o Tempo 1 é conferido pela bateria transcrita (bumbo 1/3, caixa 2/4) antes de quantizar.
  No Kiss o Tempo 1 do `.beatmap` caía no tempo 4: as notas iam todas para o tempo errado do compasso (29 ligaduras
  na barra só na guitarra). Agora 100% no tempo certo; Spring, A Vila e 3/4/6/8 não mudam.
- **Guitarra limpa:** sem bends/vibrato automáticos (no Kiss os 5 marcados eram falsos e tocavam até 1½ tom acima).
- **Figuras por pista:** guitarra/baixo não engolem a pausa curta nos tempos em tercina/sextina (baixo do Spring:
  figura certa 0,163 → 0,208); voz/melodia absorve até 1 colcheia (pausas falsas 25 → 5, com duração ±1/16
  0,922 → 0,804 — troca explicada no Cronograma).

## v6.8 — memória e velocidade do MuScriptor
- **Diagnóstico unificado (`novo2.mid`, S25, medium):** o arquivo bate 96% com a réplica da bancada v6.7 (guitarra
  1.442/1.588 notas certas, figura 0,831; baixo 1.067/1.132, figura 0,870), deslocado de exatamente 1 compasso em
  relação ao gabarito, sem deriva. O `.mid` ruim anterior era o **Basic Pitch**: o large estourou o heap Java
  (`allocateDirect` de 261.881.875 bytes, teto 512 MB) e a queda foi silenciosa.
- **Cache KV nativo:** cache e saída `kv_new` do decodificador em memória nativa (calloc zerado, `NewDirectByteBuffer`,
  saída "pinada" do ORT, liberação garantida no `finally`/`close`, inclusive ao Cancelar). Heap Java do KV: 0 (antes,
  no large, cache 262 MB + 2 cópias de 167 MB do prefixo). Tokens idênticos à v6.7 na bancada (small e medium).
- **Queda visível:** escolhida → medium → small → Basic Pitch; cada degrau só abre com RAM livre ≥ pesos + pico do
  cache + 1,2 GB, com aviso **âmbar** (desceu de variante) ou **vermelho fixo** (Basic Pitch) no topo do relatório.
- **Threads:** sem o teto fixo de 4; no Estúdio HD os 3 primeiros blocos medem 4/6/8 threads e fica a mais rápida;
  spin-wait só no decodificador; bateria ≥ 42 °C ou app em segundo plano → 4 threads sem spin.
- **SoundFont `.sf2` do usuário** lida pelo C++ direto do arquivo (antes: o arquivo inteiro no heap Java).
- **Seletor do MuScriptor** em cartões: nome, tamanho, estado explícito ("Em uso", "Baixada", "Não baixada") e botões
  no mesmo cartão. O large continua **experimental** até ser validado no S25.

## v7.0 — marco final (Estúdio offline concluído)
- **7 abas:** Palco, Mixer, Setlist, Afinador, Gravar, Vídeo e **Estúdio** (partitura/TAB pelo alphaTab, cifra sincronizada,
  letra, edição touch, sintetizador `.sf2`, importação Guitar Pro/MIDI/MusicXML/cifra e transcrição offline do VS).
- **Transcrição no S25** (Creatures of the Night × gabarito GP3): MuScriptor **medium** 90,8% das notas de guitarra e 94,3% do
  baixo em 641 s — **padrão recomendado do Estúdio HD**; o **large** fica *Ultra / Experimental* (80,0% / 83,7%, 3,7× o tempo,
  melhor só na voz); o Basic Pitch, última queda, 37,9% / 33,7%.
- **Governador térmico bloco a bloco** com histerese (< 43,5 °C melhor contagem até 8 threads + spin; 43,5–45,9 °C 6 threads;
  ≥ 46 °C ou segundo plano 4 threads; volta a subir sozinho) e relatório com blocos por faixa e temperatura máxima.
- **Auditoria 7.5:** vazamentos de codec/arquivo no vídeo corrigidos, `.sf2` do usuário no Backup .ZIP, backup duplicado
  removido, `-Wall -Wextra -Werror` no C++ e `allWarningsAsErrors` no Kotlin, R8 no release (33,8 MB × 93,4 MB do debug).
- **Manual Oficial v7.0** com o capítulo da Aba Estúdio, também no leitor offline do Perfil.
- Próximos passos: ver **v7.1** abaixo e a FASE v7.2 no cronograma.

## v7.1 — publicada (08/12/2026; Frente 5 continua na 7.2.3 com os prints)
Detalhes, números e descartes em `CRONOGRAMA_V7_ESTUDIO.md` ("FASE v7.1" → "Execução da v7.1").

1. **Só roda o motor escolhido.** `TxPlan` monta o plano do "Motor por pista" e o transcritor só o executa (motor fora do
   plano lança erro). Na V7.0 o HPSS rodava em toda guitarra isolada antes de olhar o motor e a Cifra chamava o Basic
   Pitch escondido (as "2 faixas"). Agora a **Cifra** tem motor próprio: **Notas transcritas** (padrão, 0 modelo extra;
   raiz certa em 98% × 93–95% do Basic Pitch no Kiss) ou **Basic Pitch**. PESTO só como reserva depois do MuScriptor;
   reservas em âmbar no topo do relatório + bloco "Motores executados". Cartões de pacote: `Instalado` + `Apagar`.
2. **Atualizador assinado.** Chave fixa dos Secrets no CI (Release bloqueado sem ela, certificado conferido com
   `apksigner`, `.sha256` publicado) e instalação por `PackageInstaller.Session` com validação de SHA-256, pacote, versão
   e assinatura, parando o motor de áudio antes. **V7.0 → V7.1: uma última instalação manual** (Backup .ZIP →
   desinstalar → instalar → restaurar).
3. **Gravação `Áudio Puro` (padrão, bit-exato) × `Áudio Mixado`** (EQ do Mixer + Reverb/Sala + Limiter −1 dB, só no
   WAV/vídeo; o fone não muda).
4. **Setup genérico**: sem marcas fixas na UI, nome real da interface USB, "Meu Equipamento / Setup" no Perfil (backup),
   presets `Direto (Interface USB)` e `Mic do Aparelho` com migração dos backups da V7.0.
5. **Base responsiva**: classes de janela e barra lateral em paisagem/tablets; ajuste por tela com os prints.
6. **Áudio**: "Recalibrar com stems" (BPM 121,46 × 121,39 e Tempo 1 no início do compasso no Kiss, aplicado só após
   confirmação) e re-scan de solo só nos compassos marcados (medição no aparelho pendente).
7. **Blindagem 7.1.9** (antes de mesclar o PR #14): cabo USB puxado gravando → gravação parada e salva até a queda;
   WAV interrompido por queda do app reparado na abertura; WAV dividido em partes de até 2 GB sem cortar a gravação;
   aviso se o cabeçalho não fechar; Backup .ZIP restaurado em duas fases (ZIP truncado não altera nada); cancelar a
   atualização devolve o IN/OUT de antes; re-scan de solo com a mesma origem da partitura; registro local de queda com
   abertura em modo seguro. Testes: `WavFilesTest`, `BackupRestoreTest`, `AudioQuiescerTest`, `A6OriginTest`,
   `CrashGuardTest`.

## v7.2 — Estúdio de estudo (concluída em 08/12/2026)
- **7.2.1 Mixer de stems:** stems de reprodução gerados sob demanda pelo HTDemucs (estéreo 48 kHz, quadros exatos
  do VS, resíduo em "Outros"), mapeados com `mmap` no motor; Volume 0–150%, Mute e Solo por stem; tudo a 100% =
  VS bit-exato; limiter −1 dBFS na mistura; "Limpar cache de stems" no Perfil. Testes: `stemmix_test`,
  `stembuild_test`, `StudioStemsTest`. Detalhes em `CRONOGRAMA_V7_ESTUDIO.md` ("FASE v7.2").
- **7.2.2 Ferramentas de estudo:** Count-in de 1 compasso (o VS espera parado no ponto do Play), Speed Trainer
  (+5% por volta do loop A–B até o teto), Tom −6…+6 semitons pelo Signalsmith (synth junto; Palco intacto), editor
  rápido corda/casa na TAB e chave A/B stem da pista × synth da TAB. Testes: `studystudy_test`, `StudyToolsTest`.
- **7.2.3 Layout universal:** `StageLayout` decide tudo pela classe da janela (`LocalStageWindow`); Gravar com REC
  sempre à vista, nome inteiro e lixeira confirmada; ações principais ≥ 56 dp com trava; destrutivas confirmadas;
  submenus com seta 180°; animações 120–180 ms respeitando o sistema. Teste: `StageLayoutTest` (8 janelas × 5 telas).
- **Actions:** artifacts com `retention-days: 2` e limpeza automática dos APKs antigos (Releases não são tocados).

## v7.3 — polimento aba por aba (em andamento; sem Release até todas as abas aprovadas)
- **Aba 1 — Estúdio (aprovada no S25):** `StudioTab` dividido em composables pequenos (corrige o `VerifyError` do
  ART: 272 registradores num método) e guarda obrigatória do `dexdump` no CI (`tools/ci/dex_guard.py`: 120
  registradores / 3.500 instruções, teto 250, dívida antiga congelada em `tools/ci/dex_baseline.txt`).
- **Vídeo — sincronia A/V do MP4:** relógio único (CLOCK_MONOTONIC), base da câmera detectada pela proximidade, início
  do áudio pelo timestamp do Oboe, t = 0 no 1º quadro (IDR), deriva pelo relógio do hardware e ajuste
  "Sincronia Áudio/Vídeo (ms)" por entrada (Mic/USB) e FPS (30/60) — só no arquivo, nunca no monitor.
- **Estúdio — voz e pistas (bancada `tools/transcribe-lab/v73`, Kiss × karaokê e Spring × sax):**
  - **PESTO calibrado** (incluído) no stem de voz isolado: passa-banda 85–1.100 Hz sem fase + anti-pulo de oitava
    (< 180 ms). Voz do Kiss: F1 0,118 → 0,129, altura certa por quadro 0,210 → 0,254. A melodia instrumental (stem
    Outros) fica no caminho antigo.
  - **RMVPE Pro** (opcional, 180,9 MB FP16, `models-v7`, SHA-256, apagável): substitui o PESTO só no stem de voz
    isolado. Kiss F1 0,138, altura 0,279.
  - **+ Nova Pista** na Central de Faixas & Mixer: Guitarra Solo/Base, Violão, Baixo, Teclado/Synth ou Bateria,
    vazia nos compassos atuais (32 × 4/4 se vazia), salva no `.gp`, aberta no editor de TAB; as pistas manuais podem
    ser excluídas (fica ao menos 1).
  - **Medido e descartado:** gate de confiança 0,72, gate de energia −36 dBFS e fusão de vibrato (Spring 0,338 → 0,180
    com tudo junto), "2 Guitarras: Base + Solo" automático (Solo com 21–27% de acerto), bends/vibrato por YIN (0 de 17).
- **Auditoria de áudio/vídeo (Fase 2):** callback do Oboe sem lock/alocação/log/JNI (conferido); WAV da cabine com
  rampa de 5 ms no início/fim e dreno do anel na saída por cancelamento; correção de deriva do MP4 reancora quando o
  motor reabre os streams (USB plugada/desplugada); encoder de vídeo sem quadros B; rótulo "Latência Mic"/"Latência USB"
  pela entrada ativa (atualiza ao plugar). Detalhes em `CRONOGRAMA_V7_ESTUDIO.md`.
- **Partitura (alphaTab) blindada:** trava de ciclo de vida (`StudioScoreGate.kt`) contra a corrida do cursor que
  fechava o app ao abrir a partitura pós-transcrição (NPE em `internalCursorUpdateBeat`): sem posição/Play com
  renderização em voo, cursor animado só depois da fila drenada, pausa + trava antes do destroy.

## V7.7 — polimento de UI, `|◄` unificado, MediaSession e telemetria (concluída em 24/12/2026)
Branch `claude/v7.7-ui-polish` @ `fc03ceb`, merge na `main` em `5724cd1`. CI Run `51641763970`, APK `17790179953`,
**validado no Galaxy S25**. Notas completas em `docs/RELEASE_V77.md`.
- **Cockpit:** onda azul/ciano (barras finas, média das 3 bandas, pulso de ~30 fps só tocando), `|◄` na linha do
  título, botão de Ajustes discreto, BPM sem o ruído de ±0,02.
- **Mini player do Palco:** título + `170 BPM • c. 55/155`, barra fina tocável, botões redondos `|◄` · CLICK · Play.
- **Setlist:** compacto (cabeçalho de 1 linha, busca de 42 dp, cards de 64–70 dp), Spotify aberto por padrão sem
  Ocultar, prévia que só recarrega quando muda e só com permissão de mídia protegida (`4086cb5`).
- **Afinador:** grade simétrica em pé e deitado; o modo compacto segue a decisão real das duas colunas
  (`LocalPaneTwoColumns` + `StageLayout.adaptiveTwoPane`); arco deitado só com -50/-25/0/+25/+50.
- **Estúdio:** barra do instrumento com o nome inteiro, A · Stem | B · Synth só com stems, coluna deitada de 276 dp,
  "Carregando partitura..." e cache de 1 partitura.
- **Tela de bloqueio:** `StageMediaSessionHelper` (ver "Estado atual").
- **Pendente não-bloqueante:** *A Vila* em Personalizado — teste físico adiado por calor ambiente (~38 °C); validar
  antes do A/B do `onnxruntime` na v7.8. Logs `MetronomePerf`/`AlphaTabPerf` do S25 ainda não coletados.

## V7.5 — Palco em Cockpit + sub-abas, cadastro universal, medidor de pico e pratos do ADTOF calibrados (branch `claude/v7.5-palco-layout-adtof`)
Só Kotlin / Jetpack Compose: `AudioEngine.cpp`, as regras da grade unificada do Palco e os motores do Estúdio
(MuScriptor, HTDemucs, Transkun, Beat This!) não mudaram. `stagereaper.versionName` = **7.5**.
- **Cadastro universal (`StageRegistry.kt`):** fonte única dos nomes cadastrados em Perfil → Meu Equipamento
  (aparelho, interface USB, mesa) e de Perfil/Banda.
  - O chip de entrada mostra `IN: Samsung S25` (mic interno) ou `IN: Joyo Momix` (USB), nunca "Mic do aparelho".
  - A saída mostra destino e canais juntos (`OUT: Samsung S25 • LR`, `OUT: Joyo Momix • L=VS / R=Click`) e abre um
    BottomSheet de roteamento (VS/Click L/R/LR/Mudo, atalhos, saída ligada/muda, Hardware).
  - Identidade `TH • Thriller ▾` / `LR • Leandro ▾` igual nos dois modos.
  - O aparelho, a interface e a mesa entram na 1ª linha do relatório do Estúdio.
- **Medidor de pico (`InputSignalPeakMeter.kt`):** barra de 12 dp sempre visível sob/ao lado do `IN`, em dBFS de −48
  a 0, com leitura tabular.
  - Faixas: verde (−48 a −12), âmbar (−12 a −3), vermelho (≥ −3).
  - Peak Hold de 1,5 s com queda suave.
  - LED `CLIP` em ≥ −0,5 dBFS, retido 4 s ou até o toque.
- **Cabeçalho (`PalcoTopHeader.kt`):** IN + medidor, OUT, Tela e a pílula de temperatura (toque abre RAM/CPU) numa barra
  só em retrato (a faixa separada do HUD saiu); em paisagem, banda · IN + medidor · OUT · Tela · °C · skin · perfil ·
  Sair numa linha. `StageReaperApp` intocado: as barras antigas viraram cascas que delegam.
- **Palco (`PalcoCockpitDeck.kt`, `PalcoSubTabs.kt`, `PalcoPanes.kt`, `PalcoCalibrationSheet.kt`):**
  - Cockpit fixo:
    - LEDs pulsando com mola;
    - BPM com `÷2 −1 +1 ×2` (mín. 48 dp; o `×2` não corta em paisagem);
    - barra do VS com `c. X/Y`;
    - `TAP · CLICK · TOCAR VS`, só CLICK e TOCAR VS preenchidos, pulso no Tempo 1 e háptico firme;
    - Vol. Click e Vol. VS finos;
    - gaveta `Ajustes ▾` com Sub, Acento 1, Virada Composta, Count-In, Link Click, Auto-Sync, Banda, Compasso e Saída
      Click.
  - 4 sub-abas com pílula deslizante (mola) e `AnimatedContent`: Letra & Deixas (padrão), Loops & Cues (LOOP 1/2/4/8 +
    Hot Cues + seções + Loop A-B numa grade só; o "Loop 2 comp." do editor de grade e os pads repetidos do mapa
    saíram), Mapa & Grade, VS & Spotify.
  - Paisagem: rail · Cockpit · sub-abas em largura plena. Colunas estreitas usam rótulos curtos (nada de "REFERÊNC / IA").
  - Fundo de console `#0B0F14`.
- **Pratos do ADTOF (`StudioCymbalCalib.kt`, só no Estúdio):** sobre a curva de ativação dos pratos:
  1. refratário de 130 ms com re-ataque por proeminência ≥ +0,25;
  2. transiente 5–16 kHz no áudio da bateria (razão ≥ 1,45);
  3. limiar 0,42 a ±35 ms de bumbo/caixa e 0,58 longe deles;
  4. Crash 49/57 × Ride 51, com velocity de 55 a 127.

  A grade do Palco continua usando o pico do ADTOF em C++ sem mudança.
- **Ajustes do teste no S25:**
  - Retrato: a coluna do Palco rola; o card das sub-abas tem ≥ 340 dp e o toque numa sub-aba rola até ele.
  - Paisagem: passos de BPM em uma linha com padding de 2 dp (o dígito do `÷2`/`×2` não some); a coluna do Cockpit
    rola com espaçamento enxuto.
  - Medidor do cabeçalho com mínimo de 76 dp em paisagem.
  - O painel ROTEAMENTO DE ÁUDIO abre inteiro (`skipPartiallyExpanded`) e rola.
  - Chave **Filtro Pratos: ON / OFF** no cartão do ADTOF; o relatório diz "calibrado" ou "padrão".
- **Layout definitivo do Palco (teste no S25):**
  - **Cabeçalho (`StageGlobalHeader.kt`):** linha de hardware em 3 zonas — `IN` com submenu (esquerda), `OUT: S25`
    curto + `Tela` com submenu (centro), `°C` (direita) — e faixa dedicada do medidor de entrada (dBFS + CLIP), em pé e
    deitado.
  - **Sub-navegação reutilizável (`StageSubNav.kt`):** `StageSubNavBar` (em pé, acima da barra global) /
    `StageSubNavRail` (deitado, 68 dp ao lado do trilho global), com Cockpit · Letra · Loops · Mapa · VS. O layout de
    3 colunas foi descartado.
  - **Cockpit:** pilha aprovada em pé; 2 zonas deitado (anel + passos 44% · música, disparos, faders e Ajustes 56%).
  - **Letra, Loops, Mapa e VS** em largura plena, com a **mini-barra de transporte** (`PalcoMiniTransportBar`, 46 dp:
    BPM • c. X/Y, CLICK, VS).
  - **Letra (`PalcoLyricsPane.kt`):** `Rolagem Auto: ON/OFF` salvo (ON por padrão); verso ativo pelo VS ou, só com o
    Click, por compasso/tempo do motor + BPM; centraliza o verso; arrastar pausa 3 s e retoma sozinho.
- **Anel de BPM (`BpmPulseRing.kt`):** Canvas + graphicsLayer, um segmento por pulso.
  - Flash no Tempo 1 com decaimento, acendimento 2..N e onda de fechamento.
  - Âmbar de pré-virada antes de troca de fórmula ou de seção do mapa.
  - A fase sai do tempo do motor lido a cada quadro (`withFrameNanos`, sem `delay()`).
- **Calibrar transcrição:** cartão **Calibração de pratos (ADTOF 4 etapas)** acima do disparo duplo (mesma preferência
  da chave do Estúdio); perfis em título + subtítulo (`Calibrado` / `Recomendado`) sem quebrar palavra.
- **Cores pela skin:** medidor (faixas VU da paleta), fundo do cabeçalho e textos dos botões sem cores fixas.
- **Fora do escopo (o motor não expõe):** medidor `VU / OUTPUT` e `MONITOR L/R`. O `NativeAudioBridge` só entrega o
  nível da entrada, e criar a leitura de saída exigiria mudar o C++ do motor. O medidor de entrada continua no
  cabeçalho.
- **Testes:** `StageV75Test.kt` (cadastro universal, Peak Hold/CLIP, crash duplo × cauda contínua, transiente, ride ×
  crash, sub-abas, Cockpit, rolagem pelas regras de `PalcoLayout.kt`, filtro de pratos desligado, `OUT: S25`, 5 sub-abas, barra × trilho, Cockpit
  em 2 zonas, mini-barra, anel de BPM, verso ativo + pausa de 3 s, chaves salvas, perfis sem quebra).
- **dex-guard:** dívida 30 → 27 (vsCard ×2 e lyricsCard eliminados; `PalcoTab$lambda$37` só mudou de número para
  `$lambda$14`). `StageReaperApp` inalterado (241/15173).

## v7.6.8 — Estúdio: rótulo pelo stem HD, grade do Palco na partitura, andamento à prova de rubato e teclado em pauta dupla (concluída — Release V7.4, PR #20 na `main`)
**Status: concluída e validada no Galaxy S25** (15/12/2026) em *Abandoned* e *When The Lights Are Down*. CI run `49630815889` (dex-guard OK: dívida 30 de 30, `StageReaperApp` inalterado em 241 registradores, métodos novos e alterados abaixo de 120). Publicada como Release **V7.4** (rodada v7.6.8), com o APK assinado pela chave fixa.
- **(A) Rótulo das notas do MuScriptor pelo stem:** o medium põe a banda quase toda no "piano". Com os stems do
  Estúdio HD válidos para o VS, cada nota não percussiva mede a fundamental + 2º harmônico (±3%, Goertzel com Hann)
  em baixo, guitarra, voz, piano e outros. Se um stem domina ≥ 1,3× o segundo e a altura cabe na pista, a nota vai
  para ela; senão fica o rótulo do modelo. "Outros" dominante nunca vira pista. Na bancada (*Abandoned*): teclado
  1762 → 1113 notas (gabarito 1185), voz F1 0,08 → 0,32, baixo 0,18 → 0,33. O relatório lista as trocas
  ("Teclado→Baixo N").
- **(B) Centro/lados da grade carimbados pelo VS:** `gridmid_<carimbo>.f32` / `gridside_<carimbo>.f32` (gravação em
  `.tmp` + rename, versões antigas apagadas). Antes o `mid.f32` só era gerado se não existisse, e o Beat This! podia
  ler o áudio de outro VS.
- **(C) Grade do Palco na partitura:** além do mapa travado da faixa, o cache `grid_unified_v763` do mesmo VS
  (confiável) passa a ser a grade da partitura, sem refazer o Beat This! nem mover o Tempo 1. Quando a grade neural é
  escolhida, as batidas da introdução sem bateria (antes da 1ª sequência densa de golpes) são trocadas pela régua do
  groove (mediana de 16 intervalos), projetada para trás; o Tempo 1 continua na mesma batida.
- **(D) Mapa de andamento à prova de rubato:** compasso fora de 0,5×–2× do BPM da grade vale o BPM da grade (fim do
  "♩ = 400"); antes da entrada da bateria vale o BPM da grade; mudança só se ≥ 3% e sustentada por ≥ 2 compassos. A
  sincronia continua nos sync points por compasso.
- **(E) Teclado em pauta dupla:** programas GM 0–7 viram `Kind.KEYS`, com clave de sol + clave de fá, divisão em C4
  (MIDI 60), quando há notas dos dois lados. A pauta foi extraída para um helper privado (`fillStaff`), que deixa o
  `toScore` menor no DEX.
- **(F) Teclado limpo:** ataques a ≤ 35 ms do 1º do grupo viram um acorde só (antes: "apojaturas" e quiálteras
  falsas). Notas < 60 ms com velocidade < 45 (harmônicos do pedal) saem.
- **(G) Diagnóstico:** o relatório traz o CRC32 do mel do 1º bloco com som (com média e pico) e os 32 primeiros tokens
  dele, para reproduzir o mesmo bloco na bancada.
- **Testes:** `StageV768Test.kt`, todos sintéticos, sem áudio nem MIDI protegido.

## v7.6.7 — MuScriptor em CPU fp32 e isolamento entre músicas no Estúdio (sem Release, PR #20)
- **MuScriptor:**
  - no S25, a sessão XNNPACK colapsou as classes de instrumento: "piano 1873 · bateria 22", Guitarra 0, Baixo 0;
  - o decodificador agora roda sempre no CPUExecutionProvider em fp32 puro, sem XNNPACK (o codificador já era CPU),
    como na bancada, que ouve piano, bateria, voz, guitarra e baixo no mesmo medium;
  - o mapeamento foi conferido com o MIDI do site oficial para *Abandoned*: piano elétrico (programa 2) 1185, voz (52)
    414, guitarra distorcida (29) 389, bateria 413, baixo (33) 186;
  - todas as faixas caem na pista certa. Só a extensão da voz descartava 2 notas (34); agora ela vai de 34 a 88.
- **Isolamento:** as contagens idênticas (MuScriptor 1895, ADTOF 289, Transkun 1021, RMVPE 322) são de motores
  determinísticos rodando sobre o **mesmo áudio**. Os caches já são chaveados pelo VS (carimbo da separação, `vs22`
  carimbado, hash do cache bruto); o furo era o VS escolhido na biblioteca do Palco sem vínculo, que o Estúdio
  transcrevia e salvava na música ativa. Agora:
  - transcrição e stems só rodam com o VS vinculado à música;
  - o relatório abre com "VS transcrito: nome · duração · impressão digital";
  - o `vs22` da recalibração também passou a ser carimbado.
- **Testes:** `StageV767Test.kt`.

## v7.6.6 — Estúdio: MuScriptor com RAM realista, sem corte, caches carimbados (sem Release, PR #20)
- **MuScriptor sem corte:** o corte preventivo da v7.6.5 saiu. Na bancada, em *Abandoned*, baixo, guitarra e voz só
  aparecem depois de 180 s (73% da música), e o corte na metade jogaria tudo fora.
- **RAM realista:**
  - estimativa = pesos ×2 (cópia do XNNPACK) + cache KV, cerca de 0,97 GB no medium;
  - folga = limite de memória baixa do Android, mínimo 512 MB (antes, 1,2 GB fixo);
  - 3 leituras com 2 s de intervalo antes de desistir;
  - no relatório: livre, exigido, folga, limite e total, com 2 casas decimais.

  O S25 com 1,8 GB livres agora roda o medium (exige 1,47 GB).
- **Diagnóstico:** linha "MuScriptor ouviu: piano · bateria · voz · guitarra · baixo…" com o que ele transcreveu antes
  do filtro por pista.
- **Tela apagada:** 6 threads, e não mais 4. O corte térmico de 46 °C (4 threads) continua.
- **Caches carimbados:** `vs22_<tamanho>_<data>.f32` e `<stem>_harm_<tamanho>_<data>.f32` gravados via `.tmp` →
  rename. Versões antigas, legadas e `.tmp` interrompidos são apagadas. VS trocado ou stems re-separados não são mais
  lidos do arquivo velho.
- **Limpeza:** no início de cada transcrição/separação, sobras de processo morto (provisórios, `.noroom`, `.part`,
  `.tmp`) de qualquer música são apagadas.
- **Relatório:** a transcrição pelo separador sempre diz o que houve com os stems de reprodução (publicados, já
  prontos, sem espaço, separação reaproveitada, incompleta, falha). O motor de voz aparece como "RMVPE Pro" quando é
  ele que roda.
- **Testes:** `StageV766Test.kt`, `MuMemoryTest` atualizado, `StageV765Test` sem o corte.

## v7.6.5 — Estúdio: tela acesa, stems da transcrição, MuScriptor sem desperdício e partitura na grade do Palco (sem Release, PR #20)
- **Tela acesa:** a flag já era aplicada na raiz do app (`StageReaperApp`), mas a regra **soltava** a tela durante a
  transcrição/stems com o player parado, mesmo com "Tela:ON". Agora a tela fica acesa:
  - com "Tela:ON", em qualquer aba;
  - enquanto houver transcrição/stems em andamento, liberando sozinha ao terminar.

  O Modo OLED segue escurecendo a tela no processamento.
- **Segundo plano / stems:**
  - A transcrição já rodava num ForegroundService `dataSync` com `PARTIAL_WAKE_LOCK` e gravação atômica.
  - "6 stems" no relatório × "sem stems" na pílula não era estado corrompido: a separação da transcrição ficava só no
    cache da transcrição (22,05 kHz), e a pílula mostra os stems de **reprodução**.
  - Agora a mesma separação grava a saída estéreo numa pasta provisória. Depois que a transcrição inteira foi salva, os
    stems 48 kHz são montados numa pasta `.part` e trocados com um rename: interrompida, nada é publicado.
  - A `grid.json` antiga é apagada quando a nova transcrição não tem grade própria.
- **MuScriptor:** novo corte preventivo (`MuEarlyCut`). Com metade da música decodificada, ≥ 150 notas de outros
  instrumentos e nenhuma das pistas pedidas, para ali e as pistas vão direto aos motores embutidos.
  - *Abandoned*: o medium gastou 299 s para devolver 0 notas de Guitarra/Baixo/Voz.
- **Partitura × grade:** quando o mapa do VS é a grade unificada do Palco (Beat This! + ADTOF) ou uma revisão manual, a
  transcrição usa essa grade, sem refazer o Beat This! nem mover o Tempo 1. Partitura, cursor, synth e Palco passam a
  usar a mesma grade.
  - Antes, em *Abandoned*, a intro rubato virava compassos a 151,9 / 214,3 / 266,7 BPM.
- **Player:** o synth é convertido para quadros do VS pelos mesmos sync points do cursor e toca no playhead nativo
  junto com o VS e os stems; o ajuste fino move cursor e synth juntos (testado).
- **Testes:** `StageV765Test.kt`.

## v7.6.4 — Beat This! fora da oitava do motor, validado pelo ADTOF (sem Release, PR #20)
- **Caso:** em *Abandoned* (Kamelot) o motor nativo trava em 111,3 BPM, sem relação com o pulso real de 135.
  - A introdução de cerca de 140 s não tem bateria (rubato); depois vêm trechos em 3/4 e em 4/4 a 135.
  - O Beat This! (130–135) caía fora de qualquer oitava do mapa (`BpmOctaveLock` REJECTED, razão 1,17–1,22).
  - A grade do motor era mantida, com 72% dos golpes a mais de 30 ms da colcheia.
- **Correção (só Kotlin, `StageGridUnifier`):** no REJECTED com ADTOF disponível, o Beat This! roda de novo **sem**
  `refBpm`. A grade neural só substitui a do motor se o encaixe dos golpes do ADTOF for:
  - ≤ metade do erro da grade nativa;
  - ≤ 0,10;
  - com ≥ 64 golpes e BPM entre 40 e 250 (`RejectRescue`).
- **Bancada:**

  | Faixa | Encaixe Beat This! livre × nativa | Resultado |
  |---|---|---|
  | *Abandoned* | 0,054 × 0,233 | aceita, 135 BPM |
  | *Spring Yard Zone* (única calibrada que chega ao REJECTED) | 0,248 × 0,194 | recusa, motor mantido como antes |

  NED, Kamelot e Kiss nem chegam ao REJECTED (razões 1,028 / 1,008 / 0,989).
- **Limites (sem mudança nesta entrega):**
  - a grade neural tem um compasso só para a faixa inteira;
  - a régua da introdução sem bateria continua reta;
  - 7/8 e 5/8 foram descartados (*Abandoned* não tem compasso ímpar).
- **Testes:** `StageV764Test.kt`.

## v7.6.3 — Palco no mapa unificado mesmo com cache antigo, timeout ou análise sem resultado (sem Release, PR #20)
- **Causa (auditoria de 14/12, 16:12):** na v7.6.2 o Palco ainda abria *When the Lights Are Down* em 85. O BPM vem do
  mapa que está **no motor**, e o `StageGridUnifier` deixava lá o mapa nativo de 85 em três caminhos:
  - cache antigo `grid_unified_v761` com o JSON nativo (gravado pela v7.6.1);
  - análise sem resultado, que ainda gravava o `nativeJson` no cache;
  - timeout, que não importava nada.

  O painel mostrava o automático unificado salvo (169,994, 74%), o Palco abria em 85.
- **Correção (só Kotlin, `StageGridCache.kt`):**
  - a pasta passa a ser `grid_unified_v763` e as antigas são apagadas uma vez (só cache: revisões manuais ficam no
    workspace e não são tocadas);
  - o cache aceita e grava só a grade unificada (`gridEngine` = `beat_this+adtof/…`);
  - em timeout ou análise sem resultado, o automático unificado salvo para o mesmo áudio (fingerprint) volta ao motor
    como reserva;
  - o BPM inicial do Palco e o Play durante a análise usam o BPM do mapa salvo da faixa, não o `manualBpm` legado.
- **Blindagem:**
  - análise sem resultado não se repete a cada carga na mesma sessão (só com "Recalcular grade");
  - o Play continua numa corrotina e não espera a análise da grade;
  - motor C++ e algoritmos de grade sem mudança.
- **Testes:** `StageV763Test.kt` (cache só unificado, `nativeJson` nunca no cache, reserva por fingerprint, BPM inicial
  e de Play, sem laço de reanálise).

## v7.6.2 — tempo certo na abertura, Tempo 1 realinhando o motor e relógio do mapa tolerante (sem Release, PR #20)
- **BPM na abertura:** o mapa confiável do VS vence o BPM antigo salvo na música. No S25, *When the Lights Are Down*
  abria em 85: havia 85 salvo, o Auto-Sync começa desligado e o motor tocava a grade reta a 85 com o mapa de 169,994
  carregado. Um aviso discreto no MAPA DO VS diz quando um BPM legado foi ignorado.
- **Ajustes do Tempo 1:**
  - todo ajuste (inclusive o Ajuste fino) realinha o BPM do motor ao mapa;
  - na grade reta a grade desliza inteira, sem perder os trechos 12/8 e a Virada Composta.
- **Relógio do mapa:** aceita até 0,5 BPM de diferença (170 × 169,994, 121 × 121,39). Antes, BPM arredondado derivava
  55,8 ms/min no Kamelot de mapa variável e 191 ms/min no Kiss. −1/+1/TAP continuam trocando o andamento de propósito.
- **Cache e loop:**
  - um timeout da análise não grava mais a grade nativa como unificada;
  - trocar de faixa zera o loop.

## v7.6.1 — pico falso, Steady-First, 12/8 contínuo com aviso prévio e MAPA DO VS sem duplicações (sem Release, PR #20)
- **Pico falso do Beat This!** sai antes do preenchimento de lacunas: *When the Lights Are Down* sem batidas extras
  (Tempo 1 certo entre 122 s e 209 s). NED, Kiss e Spring ficam com grade idêntica.
- **Steady-First:**
  - bateria (ADTOF) a menos de 15 ms da reta → grade reta, BPM com 3 casas, oscilação zero, Andamento Fixo
    (NED 145,999, Kamelot 169,994);
  - deriva real → Mapa Variável (Creatures of the Night 39 ms; faixa ao vivo ±3%).
- **12/8 contínuo e aviso prévio:**
  - 12/8 contínuo nos c. 79–133 do NED, sem quebrar na virada de bateria do c. 109;
  - **aviso prévio** discreto (tic agudo, ganho 0,45) no Tempo 1 do c. 78, 1 compasso antes da entrada do 12/8.
- **MAPA DO VS:**
  - LOOP e Hot Cues aparecem uma vez só;
  - saem "Marcar Tempo 1 no playhead" e "Ouvir do Tempo 1";
  - painel sempre recolhido (também depois de revisado), com detalhes técnicos e candidatos atrás de
    "▸ Detalhes técnicos".

## v7.6 — Virada Composta audível, oitava e Tempo 1 pelo ADTOF, editor de grade com onda 3 bandas (sem Release, PR #20)
- **Virada Composta audível:**
  - acento duplo (2000 + 2600 Hz, 70 ms) no Tempo 1 da entrada e da saída do 12/8;
  - tercinas equilibradas com Sub ligado;
  - o botão Compasso em 4/4 (igual ao mapa) não desliga mais a virada;
  - provado no motor completo (`tools/beatmap-lab/virada_sim.cpp`).
- **Oitava pelo ADTOF:** *When the Lights Are Down* (Kamelot) passa de 85,0 para **170,0 BPM**. NED, Kiss e Spring
  ficam inalterados.
- **Tempo 1 pela bateria (zero-touch):** fase do compasso pela entrada consistente de bumbo/caixa/prato; régua
  projetada até 0:00.
- **MAPA DO VS limpo:** com a grade unificada automática mostra só "BPM • compasso • Sincronizado" e **Ajustar grade**.
- **Editor de grade:**
  - onda real em 3 bandas (graves, médios, agudos);
  - Tempo 1 dourado com o nº do compasso, tempos 2–4 em ciano;
  - agulha do VS em tempo real e arraste com o dedo;
  - barra de transporte: Tocar/Parar, Loop 2 comp., Cravar Tempo 1 agora, ◀/▶ 1 tempo, Ajuste fino ±50 ms.
- **Loops quantizados** (1/2/4/8 compassos) e **4 Hot Cues** por áudio, cravados na cabeça do compasso, mais saltos
  para as seções (ex.: c. 79 12/8, c. 108 4/4).

## v7.5.2 — calibração final do Mapa Variável e Virada Composta (sem Release, PR #20)
- **Mapa Variável é o padrão da grade unificada** (Beat This! + ADTOF). No S25 ele chegou a ~97% de sincronia em
  Nothing Ever Dies, acima do Andamento Fixo, que continua como opção manual.
- **Filtro anti-jitter nos trechos 12/8 e 6/8:**
  - a fase fica ancorada nos golpes do ADTOF nas tercinas;
  - cada batida segue uma reta local em janelas de 4 batidas;
  - rampa de 4 batidas na entrada e na saída do trecho.
  - NED, c. 79–108 (clique × banda): pior compasso 14,7 → 3,6 ms; média 3,9 → 0,9 ms. Fora dos trechos nada muda.
- **Chave Virada Composta: ON / OFF** no card Ajustes do Click:
  - ON (com Compasso Auto): os 4 pulsos seguem iguais, os LEDs viram 4 grupos de 3 (12/8) ou 2 de 3 (6/8), o Sub
    ligado vira tercina e o Tempo 1 da entrada e da saída tem timbre próprio;
  - OFF: 4/4 na faixa inteira.
- **Testes:**
  - `compound_turn_test.cpp` (host);
  - `StageCompoundSmoothTest`: oscilação < 3 ms, fase contínua no c. 79 e no c. 108, chave e LEDs.

## v7.5.1 — grade sem o 142,85: correção no motor, auto-cura e Refazer grade (sem Release, PR #20)
- **Causa raiz (provada na bancada, bit a bit igual ao S25):** ao carregar um VS, o motor herdava o modo variável do mapa
  anterior (`AudioEngine.cpp`); o rastreador forçado perdia o pulso no trecho 3:2 do Nothing Ever Dies e publicava
  **142,85 + 3 mudanças**, enquanto o andamento real é 146,0 fixo. Erro de grade, não de relógio: o fixo 142,85 abria
  +5,9 s até o fim; conversão 44,1→48 kHz, atraso do codificador e relógio Oboe não acumulam.
- **Motor nativo (aprovado nesta rodada):**
  - carregar VS nunca herda o modo variável;
  - BPM pelo aglomerado dominante de intervalos, sem o degrau do hop;
  - a polirritmia (4:3, 5:3, 5:4…) deixou de contar como mudança de andamento.
  - NED forçado: 142,85 → **146,30, 0 mudanças, atraso máx. ≤ 10 ms**; Kiss e Spring sem modo forçado inalterados.
- **Palco:**
  - mapa salvo corrompido (metades 146,2/146,1 × principal 142,85) é trocado sozinho pela grade unificada quando não
    há edição intencional; com BPM digitado ou compasso escolhido, o card pede confirmação;
  - **⟳ Recalcular grade** no topo do MAPA DO VS refaz tudo do zero (análise nova + Beat This! + ADTOF);
  - Andamento Fixo e Mapa Variável só usam grade saudável;
  - a grade unificada vale também com revisão salva; corrigida a regressão da v7.5 que deixava de salvar.
- **Estúdio:**
  - a escolha da grade conta batidas a cada 10 s: o encaixe por semicolcheia não via batidas perdidas (Kiss forçado
    perdia 4); a regra vale no Palco também;
  - **Refazer grade da partitura** no menu ⋯ requantiza as notas salvas na grade atual do VS, sem rodar o MuScriptor,
    e atualiza `grid.json`, `tx_raw.bin` e `tx_report.txt`;
  - o relatório mostra o título completo da faixa ("Nothing Ever Dies", não "nothing").
- **Testes:**
  - `flywheel_test.cpp` (host, áudio sintético 146 BPM com trecho 3 contra 4) falha no código antigo;
  - `StageGridHealTest` (auto-cura, contagem de batidas, Refazer grade, título);
  - dex-guard ≤ 120 registradores.

## v7.5 — Palco na grade do Estúdio, relógio mestre e Metrônomo no padrão do Mixer (sem Release)
- **MAPA DO VS = mesma grade do Estúdio** (Beat This! + ADTOF + `.beatmap v5`):
  - Nothing Ever Dies passa de 142,9 com "3 mudanças de andamento" para **146,0 fixo + 12/8 nos c. ~80–100**;
  - roda uma vez por áudio, com cache novo.
- **Controle manual soberano:**
  - BPM digitado, Andamento Fixo × Mapa Variável e compasso Auto/4/4/3/4/6/8/12/8;
  - confiança única: o topo mostra o mesmo número do card.
- **Auto-Sync:**
  - com VS tocando segue o mapa (microfone fora); sem VS ouve a entrada IN;
  - -1/+1/TAP/BPM digitado travam o andamento.
- **Relógio mestre:**
  - clique, VS, Cabine e partitura no mesmo relógio de quadros;
  - cursor da partitura sem os degraus do callback;
  - MP4 com corretor de deriva (testado em 20 min).
- **Visual:**
  - Metrônomo e MAPA DO VS com cards, faders ciano e botões M/S do Mixer;
  - LEDs e régua binários/ternários;
  - cabeçalho do modo foco sem truncar o nome da banda.

## v7.4 — transcrição calibrada (em andamento, PR #20; sem Release)
- **Ponto de restauração:** Release **V7.3** (v7.3.0) com o APK estável da fase v7.3.
- **Bancada Nothing Ever Dies × `.mid` do site do MuScriptor:** a decodificação do app já batia com o site (guitarra
  F1 0,816, baixo 0,946, bateria 0,901). O que se perdia era depois do modelo: Cordas descartadas e notas longas
  cortadas pelo escritor da partitura (só 23% inteiras).
- **Perfis** (menu ⋯ → Calibrar transcrição):
  - **Cru (IA Pura)**: a v7.3.
  - **Calibrado (Recomendado)**: uma pista por programa GM com piso de 40 notas (Cordas 0 → 0,860) e Voz 2 / Let Ring
    (notas longas 23% → 61%).
  - **Personalizado**: costura de 5 s, harmônicos, refratária, snapping, lacunas, bends/vibrato e Base × Solo — todos
    medidos e desligados por padrão (pioraram ou não mudaram as métricas).
- **Cache bruto** (`tx_raw.bin`): trocar perfil/chave regera a partitura sem rodar rede neural (pós-processamento < 50 ms).
- **alphaTab 1.8.4** (corrige na origem a corrida do cursor; trava mantida). A 1.9.0 exige Kotlin 2.4/AGP 9.
- **Varredura A/V:**
  - player de take da cabine liberado em qualquer falha;
  - galeria de vídeo não fecha com vídeo apagado;
  - WAV do vídeo com cabeçalho seguro e parada no erro de disco.
  - Detalhes e tabela completa em `CRONOGRAMA_V7_ESTUDIO.md`.
- **Auditoria de sincronia (2ª rodada):**
  - Grade do Beat This! refinada: NED 142,9 fixo → 146,0 real, sem deriva.
  - Andamento por compasso e 12/8 por seção, nos campos do próprio `.beatmap v5`.
  - MuScriptor compensado em −20 ms.
  - A partitura não some mais ao trocar de pista.
  - Relatório com música/data/perfil, Copiar/Compartilhar e "Ver relatório" no menu ⋯.
  - "Outros" repetido omitido no Calibrado.

