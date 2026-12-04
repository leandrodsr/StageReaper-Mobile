# CRONOGRAMA V7.0 — MÓDULO ESTÚDIO OFFLINE (STAGEREAPER)

> **Status Atual:** Base v6.1 estável na branch `main` (Motor C++ Oboe 48 kHz / 32-bit float, `.beatmap` v5, Setlist com vínculo manual, Mixer L/R, Afinador, Gravação WAV, Vídeo limpo e Manual Offline).  
> **Objetivo da v7.0:** Transformar o StageReaper em um ecossistema completo de palco + estudo offline no Galaxy S25 (`arm64-v8a` — todos os aparelhos-alvo são 64-bit), adicionando uma **7ª aba isolada (`Estúdio`)** com partituras, tablaturas, cifras, letras sincronizadas editáveis, sintetizador estilo Guitar Pro (`.sf2`), importação offline de arquivos da web e conversor local de MP3/WAV para MIDI.

---

## FASE 0 — ANÁLISE CRÍTICA, PESQUISA E ARQUITETURA (OBRIGATÓRIA ANTES DE CODAR)

**Regra de Ouro:** Nenhum arquivo de produção deve ser modificado antes da aprovação explícita do usuário após esta análise.

- [x] **0.1 Benchmark de Referência:** Pesquisar como os melhores aplicativos (Guitar Pro, Songsterr, Moises, MuseScore/alphaTab) resolvem renderização de partitura/tablatura mobile, sincronia áudio/MIDI e edição por toque.
- [x] **0.2 Auditoria da Base v6.1:** Inspecionar `AudioEngine.h/.cpp`, `jni_bridge.cpp`, `NativeAudioBridge.kt`, `StageModels.kt`, `StageSetlistScreen.kt`, `MainActivity.kt` e `build.gradle.kts` para mapear ganchos limpos e eventuais refatorações necessárias.
- [x] **0.3 Viabilidade & Gargalos no Galaxy S25:** Validar latência entre Oboe e UI, *time-stretch* sem alterar o tom no VS (`50%–85%`), consumo de RAM e estratégia de compressão no Git/APK (`studio_pack.bin`).
- [x] **0.4 Proposta de Layout & Ergonomia:** Definir a organização visual da 7ª aba (`Estúdio`) em retrato e paisagem sem apertar a barra de navegação.
- [x] **0.5 Parecer Técnico & Aprovação:** Apresentar o diagnóstico completo ao usuário e aguardar o "ok" antes de iniciar a Etapa 7.1.

> **Status da Fase 0 (04/12/2026):** parecer aprovado pelo usuário. Decisões registradas abaixo; execução liberada a partir da Etapa 7.1.

### Decisões aprovadas na Fase 0
1. **Base de partitura = `alphaTab` (Kotlin/Android, MPL-2.0)** — leitura GP3–GP8/MusicXML, renderização, letras, cifras, exportação `.gp`/`.mid`. Entra com **portão de validação** (build no CI + renderização no S25); se reprovar, volta-se ao renderizador próprio em Compose Canvas. O crédito "alphaTab" permanece visível na aba.
2. **Áudio sempre no Oboe (relógio mestre único):** o alphaTab roda em modo *External Media* — só desenha e recebe a posição do motor; nunca toca áudio por conta própria. O cursor segue o `playhead` real do VS descontada a latência de saída.
3. **Sync points gerados do `.beatmap` v5:** cada compasso da partitura é ancorado no frame real do VS, com ajuste de deslocamento em compassos pelo músico.
4. **Time-stretch:** `Signalsmith Stretch` (MIT) no `Estúdio`; no `Palco` o varispeed atual continua sendo o padrão (latência mínima), com "manter tom" apenas como opção desligada por padrão. Em 1,00x o caminho de áudio é idêntico ao da v6.1.
5. **Synth:** `TinySoundFont` no callback do Oboe com `tsf_set_max_voices` pré-alocado; SoundFont padrão SONiVOX (Apache-2.0, 1,3 MB) embutido + importação de `.sf2` externo. Eventos MIDI sempre em frames do VS: a transcrição da 7.4 gera uma partitura alphaTab e reaproveita o mesmo caminho.
6. **APK:** `abiFilters("arm64-v8a")`, ícone em WebP. O `studio_pack.bin` foi **descartado** (SONiVOX e Basic Pitch são pequenos e o APK já é compactado). Minify/R8 fica para a 7.5 (exige regras para JNI e alphaTab).
7. **Navegador enxuto:** somente download direto de arquivos (`.gp`, `.mid`, `.musicxml`) e colagem/captura de texto de cifra/ChordPro. Sem scraping de páginas.
8. **Formato de projeto:** arquivo-fonte importado preservado + `score.meta.json` (vínculo com VS, deslocamento de compassos, faixas). A partir da 7.3 (edição), o canônico passa a ser `score.gp` exportado pelo alphaTab. Tudo entra no Backup `.ZIP`.
9. **Restrições mantidas:** 4 relógios de áudio, `mRecLatencyTrimMs`, assinaturas JNI existentes (só funções novas), payload `.beatmap` v5 e clique em semínima (1x) por padrão.

---

## PILARES E DECISÕES TÉCNICAS (O QUE ENTRA VS. O QUE FICA DE FORA)

### O que ENTRA (100% Viável Offline no S25)
- **Aba Isolada (`Estúdio`) com Fonte Única:** Puxa o arquivo de **VS** e o **`.beatmap` v5** já vinculados à música no Setlist, sem duplicar arquivos no celular.
- **Visor alphaTab Sincronizado Estilo Songsterr + Chave Tripla de Áudio:**
  - Cursor travado no `playhead` real do `AudioEngine.cpp` (nunca por timer de UI), com sync points do `.beatmap`.
  - Chave **`SYNTH` | `VS` | `MISTO`** com `Solo`/`Mute` por trilha.
  - Velocidade sem alteração de tom (`50%`, `75%`, `85%`, `100%`) e **Loop A–B** por compassos.
- **Sintetizador Nativo C++ (`TinySoundFont` — `tsf.h`)** no callback do Oboe (`48 kHz / 32-bit float`), SONiVOX embutido + `.sf2` externo.
- **Leitor Multi-Formato:** `.gp3/.gp4/.gp5/.gpx/.gp` e `.musicxml/.mxl/.xml` via alphaTab; `.mid` por importador próprio (mesmo quantizador da 7.4); cifras `.txt`/`.cho` (ChordPro) por parser próprio.
- **Letras Sincronizadas & Editáveis sob as Notas** (letras por batida do alphaTab), aproveitando as `syncedLines` já existentes no Setlist.
- **Edição Touch-First:** barra rítmica com validação de compasso, braço interativo, grade de bateria, seletor de cifras e edição inline de letra.
- **Importação Web Enxuta:** WebView com download direto de arquivos e colagem de cifra/ChordPro.
- **Conversor Offline MP3/WAV → MIDI:** leitura em blocos do `vs_cache/<id>.pcm`, HPSS em C++, detector de bateria (3 bandas já existentes), `Basic Pitch` (<17 mil parâmetros) e quantização na grade do `.beatmap`. Expectativa: rascunho editável (baixo e bateria mais confiáveis que guitarras distorcidas em mixagem).

### O que FICA DE FORA
- **Modelos pesados de Stems (ex.: Demucs FP32 de ~300 MB):** aquece o aparelho e drena bateria. HPSS não separa instrumentos — apenas harmônico × percussivo.
- **Scraping de HTML de sites de tabs/cifras:** frágil e contrário aos termos de uso desses sites.
- **`studio_pack.bin`:** desnecessário (ver decisão 6).
- **Player próprio do alphaTab (AudioTrack):** criaria um segundo relógio de áudio.

---

## ESTRATÉGIA DE ESPAÇO NO GIT E NO APK

1. **Limite GitHub (< 100 MB por arquivo):** Nenhum binário grande commitado; SoundFonts grandes são importados pelo usuário.
2. **ABI única:** `arm64-v8a` (antes saíam 4 ABIs de Oboe, libc++ e `libstagereaper_audio.so`).
3. **Recursos:** ícone em WebP (2,1 MB → ~70 KB).
4. **Minify/R8:** avaliado na 7.5 com regras ProGuard para JNI e alphaTab (o CI gera `assembleDebug`).
5. **Projeto leve por música:** `filesDir/studio/<songId>/` (arquivo-fonte + `score.meta.json`), incluído no Backup `.ZIP`.

---

## CRONOGRAMA DE PRODUÇÃO

### Etapa 7.1 — Portão alphaTab, Visor & Sincronia com o VS
- [x] **7.1.0 Portão de Validação:** Atualizar o toolchain exigido pelo alphaTab (Kotlin 2.1, AGP 8.9, Gradle 8.13, compileSdk 35, plugin Compose do Kotlin), adicionar `net.alphatab:alphaTab`, `abiFilters("arm64-v8a")` e ícone WebP; build verde no CI com relatório de tamanho do APK.
- [x] **7.1.1 Arquitetura & Dados:** `ScoreModels.kt` + `ScoreStorage.kt` (`filesDir/studio/<songId>/`, `score.meta.json`), integração somente-leitura com o Setlist (`songId`, VS vinculado, `.beatmap`) e inclusão no Backup `.ZIP`.
- [x] **7.1.2 Importação:** `.gp3/.gp4/.gp5/.gpx/.gp` e `.musicxml/.mxl/.xml` via alphaTab, com validação e mensagem de erro amigável.
- [x] **7.1.3 Sincronia:** `ScoreSync.kt` — sync points por compasso gerados do `.beatmap` v5, deslocamento de compassos ajustável e cursor alimentado pelo `playhead` do motor (descontada a latência de saída) a cada quadro de tela.
- [x] **7.1.4 UI Visor (`StageScoreScreen.kt`):** 7ª aba `Estúdio` (índice 6, barra inferior com 7 itens em retrato e paisagem), visor alphaTab com cores do tema escuro, seletor de faixa estilo Songsterr, transporte do VS (Play/Pause, seek por toque na partitura) e chave `SYNTH | VS | MISTO` (VS ativo; SYNTH/MISTO liberados na 7.2).
- [x] **7.1.5 Build CI & Checkpoint:** Build verde na `main` (run 47338375628, sem avisos de compilação) e checkboxes marcados.

> **Portão alphaTab (04/12/2026):** aprovado no CI — alphaTab 1.6.3 compila com o toolchain novo; APK só com `arm64-v8a`; artefato comprimido de 19,9 MB → 22,4 MB (+ alphaTab e alphaSkia, compensados pela remoção de 3 ABIs e do PNG). Validação visual no S25 pendente com o APK desta etapa.

### Etapa 7.2 — Motor de Áudio do Estúdio
- [x] **7.2.1 Synth C++:** `StudioSynth.h/.cpp` com `tsf.h` no callback Oboe (vozes e 16 canais pré-alocados fora do áudio), SONiVOX embutido (`assets/soundfonts/sonivox.sf2`), importação de `.sf2` externo, lista imutável de eventos MIDI (gerada pelo alphaTab em `StudioMidi.kt`) agendada em frames do VS pelos mesmos sync points do cursor; "VS silencioso" no `SYNTH` puro sem VS vinculado.
- [x] **7.2.2 Chave `SYNTH | VS | MISTO`:** modos ativos no transporte, salvos por música; synth e VS no mesmo barramento de playback (volume/roteamento do VS).
- [x] **7.2.3 Mixer por Trilha:** folha modal com ícone do instrumento, Solo/Mute por faixa (ganho por canal MIDI somado ao CC7/CC11), volume do synth e troca de SoundFont.
- [x] **7.2.4 Time-Stretch:** `VsStretcher.h` (Signalsmith Stretch) em 50/75/85/100% com leitura à frente — latência zero em relação ao playhead, 4 relógios intactos (teste local: alinhamento ≤ 1,6 ms); bypass em 1,00x; `Palco` restaurado (velocidade e loop) ao sair da aba.
- [x] **7.2.5 Calibração Global & Loop A–B:** atraso visual do aparelho (preferência global, soma ao ajuste fino da música) e loop A–B por compassos na ordem tocada (com repetições).
- [x] **7.2.6 Build CI & Checkpoint:** Build verde na `main` (run 47368337005, sem avisos Kotlin/C++) e checkboxes marcados.

### Etapa 7.3 — Edição Touch, Letras & Importações Complementares
- [ ] **7.3.1 Letras sob as notas:** sílabas por batida, edição inline, migração das `syncedLines` do Setlist.
- [ ] **7.3.2 Barra Rítmica & Validador de Compasso** (semibreve a fusa, ponto, tercina, ligadura, pausa).
- [ ] **7.3.3 Entradas Touch:** braço (6/4 cordas, casas 0–24), grade de bateria GM, seletor de acordes.
- [ ] **7.3.4 Histórico & Exportação:** `Undo`/`Redo`, `score.gp` canônico, exportação `.mid`/`.gp`.
- [ ] **7.3.5 Importações:** `.mid` (quantizador próprio), ChordPro/TXT, WebView enxuta com download direto e colagem de cifra.
- [ ] **7.3.6 Build CI & Checkpoint.**

### Etapa 7.4 — Conversor Offline MP3/WAV → MIDI, Partitura & Cifras
- [ ] **7.4.1 Leitura em Blocos & HPSS C++** a partir do `vs_cache/<id>.pcm`.
- [ ] **7.4.2 Bateria & Acordes:** transientes de bumbo/caixa/pratos para o Canal 10 GM; cifras por compasso (cromagrama).
- [ ] **7.4.3 Basic Pitch:** teste rápido ONNX Runtime × porte da CNN para C++; inferência para baixo e linhas melódicas.
- [ ] **7.4.4 Quantização no `.beatmap` v5** (mesmo quantizador do importador `.mid`).
- [ ] **7.4.5 Build CI & Checkpoint.**

### Etapa 7.5 — Auditoria Final, Manual v7.0 & Fechamento
- [ ] **7.5.1 Varredura & Estresse:** troca `Palco` ↔ `Estúdio`, memória, rotação, restauração de backup `.ZIP`.
- [ ] **7.5.2 Otimização de APK:** avaliar Minify/R8 com regras para JNI e alphaTab.
- [ ] **7.5.3 Manual Oficial v7.0** (`MANUAL_STAGEREAPER.md` + leitor offline no Perfil).
- [ ] **7.5.4 Fechamento na `main`:** build final sem warnings e cronograma concluído.
