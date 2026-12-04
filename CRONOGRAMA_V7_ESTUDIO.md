# CRONOGRAMA V7.0 — MÓDULO ESTÚDIO OFFLINE (STAGEREAPER)

> **Status Atual:** Base v6.1 estável na branch `main` (Motor C++ Oboe 48 kHz / 32-bit float, `.beatmap` v5, Setlist com vínculo manual, Mixer L/R, Afinador, Gravação WAV, Vídeo limpo e Manual Offline).  
> **Objetivo da v7.0:** Transformar o StageReaper em um ecossistema completo de palco + estudo offline no Galaxy S25 (`arm64-v8a` — compatível com outros aparelhos, mas com foco total nele), adicionando uma **7ª aba isolada (`Estúdio`)** com partituras, tablaturas, cifras, letras sincronizadas editáveis, sintetizador estilo Guitar Pro (`.sf2`), captura offline da web e conversor local de MP3/WAV para MIDI.

---

## FASE 0 — ANÁLISE CRÍTICA, PESQUISA E ARQUITETURA (OBRIGATÓRIA ANTES DE CODAR)

**Regra de Ouro:** Nenhum arquivo de produção deve ser modificado antes da aprovação explícita do usuário após esta análise.

- [x] **0.1 Benchmark de Referência:** Pesquisar como os melhores aplicativos (Guitar Pro, Songsterr, Moises, MuseScore/alphaTab) resolvem renderização de partitura/tablatura mobile, sincronia áudio/MIDI e edição por toque.
- [x] **0.2 Auditoria da Base v6.1:** Inspecionar `AudioEngine.h/.cpp`, `jni_bridge.cpp`, `NativeAudioBridge.kt`, `StageModels.kt`, `StageSetlistScreen.kt`, `MainActivity.kt` e `build.gradle.kts` para mapear ganchos limpos e eventuais refatorações necessárias.
- [x] **0.3 Viabilidade & Gargalos no Galaxy S25:** Validar latência entre Oboe e UI, *time-stretch* sem alterar o tom no VS (`50%–85%`), consumo de RAM e estratégia de compressão no Git/APK (`studio_pack.bin`).
- [x] **0.4 Proposta de Layout & Ergonomia:** Definir a organização visual da 7ª aba (`Estúdio`) em retrato e paisagem sem apertar a barra de navegação.
- [x] **0.5 Parecer Técnico & Aprovação:** Apresentar o diagnóstico completo ao usuário e aguardar o "ok" antes de iniciar a Etapa 7.1.

> **Status da Fase 0 (04/12/2026):** parecer técnico entregue ao usuário. Ajustes propostos ao plano (Etapas 7.1–7.5) aguardam aprovação; a Etapa 7.1 só começa após o "ok".

---

## PILARES E DECISÕES TÉCNICAS (O QUE ENTRA VS. O QUE FICA DE FORA)

### O que ENTRA (100% Viável Offline no S25 e outros aparelhos, com foco nele)
- **Aba Isolada (`Estúdio`) com Fonte Única:** Puxa o arquivo de **VS** e o **`.beatmap` v5** já vinculados à música no Setlist, sem duplicar arquivos no celular.
- **Sintetizador Nativo C++ (`TinySoundFont` — `tsf.h`):** Biblioteca C de arquivo único integrada direto ao callback do Oboe (`48 kHz / 32-bit float`), tocando bancos SoundFont GM (`.sf2`) com latência zero e suporte a importação de `.sf2` externo.
- **Leitor Universal Multi-Formato:** Suporte nativo offline a `.gp3`, `.gp4`, `.gp5`, `.gp`, `.mid`/`.midi`, `.musicxml`/`.xml` e cifras em `.txt`/`.cho` (ChordPro).
- **Visor Sincronizado Estilo Songsterr + Chave Tripla de Áudio:**
  - Cursor verde travado no `samplePosition` real do `AudioEngine.cpp` (nunca por timer de UI).
  - Chave **`SYNTH` | `VS` | `MISTO`** (permite ouvir só o sintetizador `.sf2`, só o VS real sincronizado à partitura, ou ambos juntos com `Solo`/`Mute` por trilha).
  - Controle de velocidade sem alteração de tom (`50%`, `75%`, `85%`, `100%`) e **Loop A–B** por compassos.
- **Letras Sincronizadas & Editáveis sob as Notas:** Cada sílaba ou palavra fica ancorada no tempo exato do compasso (`beatIndex`), rolando com o cursor e editável com um toque.
- **Autonomia Total de Edição (Touch-First):**
  - Barra rítmica (semibreve a fusa, ponto de aumento, tercina, ligadura, pausa) com validação matemática automática de tempos por compasso.
  - Braço interativo de cordas (6/4 cordas, casas 0–24, técnicas básicas) + Matriz visual de bateria (peças GM sem precisar decorar linhas de pauta) + Seletor rápido de cifras + Edição inline de letra.
- **Navegador Interno com Captura Offline:** Consulta sites gratuitos de cifras/tabs ou baixa arquivos `.gp`/`.mid` e salva direto no formato offline editável do app.
- **Conversor Offline MP3/WAV → MIDI & Partitura:** Processamento local a partir do VS já importado, combinando separação harmônico-percussiva (HPSS) em C++, detector de transientes/acordes e modelo neural leve quantizado (`Basic Pitch` INT8 via ONNX Runtime) travado na grade rítmica do `.beatmap`.

### O que FICA DE FORA (Descartado por Inviabilidade Técnica)
- **Modelos pesados de Stems (ex.: Demucs FP32 de ~300 MB):** Estoura o limite de 100 MB por arquivo do GitHub, aquece o aparelho e drena bateria. Substituído por HPSS em C++ + `Basic Pitch` INT8 (~6 MB).
- **Scraping direto de HTML de sites fechados:** Quebra com qualquer mudança de layout dos sites. Substituído por navegador interno assistido + importação direta de formatos abertos.

---

## ESTRATÉGIA DE ESPAÇO NO GIT E COMPRESSÃO DO APK

1. **Limite GitHub (< 100 MB por arquivo):** Nenhum binário grande será commitado solto.
2. **Pacote Comprimido (`assets/studio_pack.bin`):** O SoundFont GM enxuto (~12–15 MB) e o modelo `Basic Pitch` INT8 (~6 MB) serão empacotados em Zstd/GZIP (~8–9 MB totais no Git) e extraídos automaticamente para `context.filesDir` na primeira abertura da aba `Estúdio` (com barra de progresso rápida).
3. **Otimização de Build Gradle:** Uso de `isMinifyEnabled = true` e `isShrinkResources = true` (com regras ProGuard preservando JNI/NDK e parsers) para manter o APK final enxuto.
4. **Formato de Projeto Leve (`score.srscore.json`):** Salvo dentro da pasta de cada música no armazenamento interno (~10–25 KB por música) e incluído automaticamente no **Backup `.ZIP`** já existente no Perfil.

---

## CRONOGRAMA DE PRODUÇÃO (APÓS APROVAÇÃO DA FASE 0)

### Etapa 7.1 — Núcleo Isolado, Sintetizador C++ `.sf2` & Leitor Multi-Formato
- [ ] **7.1.1 Arquitetura & Dados:** Criar `ScoreModels.kt`, `ScoreStorage.kt` (`score.srscore.json`) e integração somente-leitura com o Setlist (`songId`, `vsPath`, `beatmap`).
- [ ] **7.1.2 Motor C++ & JNI:** Integrar `tsf.h` (`TinySoundFont`) no `AudioEngine.cpp` com controle por canal (`Solo`, `Mute`, volume, programa GM, canal 10 bateria), *time-stretch* sem mudança de tom para o VS e sincronia de relógio com o player de VS.
- [ ] **7.1.3 Parsers Multi-Formato:** Implementar importação offline de `.mid`, `.gp3/.gp4/.gp5/.gp`, `.musicxml` e ChordPro/TXT.
- [ ] **7.1.4 UI Visor (`StageScoreScreen.kt`):** Criar a 7ª aba `Estúdio` (respeitando as Skins ativas), mixer rápido de trilhas, renderização em Compose Canvas (pauta, tablatura, bateria, cifras) e barra de transporte (`SYNTH` / `VS` / `MISTO`, velocidade e Loop A–B).
- [ ] **7.1.5 Build CI & Checkpoint:** Validar build verde (Kotlin + NDK nas 4 ABIs) sem warnings e marcar checkboxes concluídos.

### Etapa 7.2 — Letras Sincronizadas sob as Notas & Editor Rítmico Completo
- [ ] **7.2.1 Camada de Letra Sincronizada:** Renderizar sílabas/palavras abaixo da pauta/tablatura, acompanhando o cursor em tempo real.
- [ ] **7.2.2 Barra Rítmica & Validador de Compasso:** Implementar figuras rítmicas (semibreve a fusa, ponto, tercina, ligadura, pausa) com preenchimento automático de pausas no compasso.
- [ ] **7.2.3 Entradas Especializadas Touch:** Braço interativo (guitarra/violão/baixo), grade de peças (bateria), piano roll compacto (teclado/voz), seletor de acordes (cifras) e edição inline de sílabas da letra.
- [ ] **7.2.4 Histórico & Exportação:** Adicionar `Undo`/`Redo` e exportação para `.mid` / `.srscore.json` (incluído no backup `.ZIP`).
- [ ] **7.2.5 Build CI & Checkpoint:** Validar build verde sem warnings e marcar checkboxes concluídos.

### Etapa 7.3 — Navegador Interno com Captura Offline (Tabs & Cifras Grátis)
- [ ] **7.3.1 WebView Integrada:** Adicionar barra de busca e navegação interna dentro da aba `Estúdio`.
- [ ] **7.3.2 Extrator Offline ("Capturar para Offline"):** Detectar cifras/tabs na página aberta ou interceptar downloads de `.gp`/`.mid`/`.musicxml` e converter direto para o projeto editável da música selecionada.
- [ ] **7.3.3 Build CI & Checkpoint:** Validar build verde sem warnings e marcar checkboxes concluídos.

### Etapa 7.4 — Conversor Offline MP3/WAV → MIDI, Partitura & Cifras
- [ ] **7.4.1 Leitura em Blocos & HPSS C++:** Ler o VS já vinculado à música em streaming (evitando `OutOfMemory`) e separar componentes harmônicos e percussivos em C++.
- [ ] **7.4.2 Detector de Bateria & Acordes:** Mapear transientes de bumbo, caixa e pratos para o Canal 10 GM e sugerir cifras por compasso.
- [ ] **7.4.3 Inferência Neural Offline (`Basic Pitch` INT8):** Rodar modelo quantizado via ONNX Runtime para linhas de baixo, guitarra, teclado e voz.
- [ ] **7.4.4 Quantização no `.beatmap` v5:** Alinhar todas as notas detectadas à grade rítmica real da música, entregando rascunho 100% editável pronto para tocar no `SYNTH`.
- [ ] **7.4.5 Build CI & Checkpoint:** Validar build verde sem warnings e marcar checkboxes concluídos.

### Etapa 7.5 — Auditoria Final, Manual v7.0 & Fechamento
- [ ] **7.5.1 Varredura & Estresse:** Auditar troca entre `Palco` e `Estúdio`, memória, rotação de tela e restauração de backup `.ZIP`.
- [ ] **7.5.2 Manual Oficial v7.0:** Atualizar o `MANUAL_STAGEREAPER.md` e o leitor offline no Perfil com o guia completo do `Estúdio`.
- [ ] **7.5.3 Fechamento na `main`:** Validar build final sem warnings e marcar todo o cronograma como concluído.
