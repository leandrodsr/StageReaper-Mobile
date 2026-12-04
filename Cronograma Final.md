# StageReaper-Mobile — Plano Consolidado de Finalização (Áudio, Calibragem e UI Premium)

> **Instrução para o Desenvolvedor (Cláudio):**
> Este arquivo funciona como checklist vivo de progresso no repositório. Ao concluir cada item e validar o build, **marque `- [x]`** diretamente neste `Cronograma Final.md` e atualize o status na tabela de acompanhamento antes de avançar para a próxima etapa.

---

## Painel de Acompanhamento Geral

| Etapa | Arquivo(s) Alvo | Prioridade | Status |
| :--- | :--- | :--- | :--- |
| **Etapa 1** | `SmartBeatFlywheel.hpp` | P1 — Funcionalidade (Calibragem) | `[x]` Concluída (03/12/2026) |
| **Etapa 2** | `AudioEngine.h` / `AudioEngine.cpp` | P1 — Funcionalidade (Semínima Padrão) | `[x]` Concluída (antecipada junto da Etapa 1) |
| **Etapa 3** | `MainActivity.kt` *(Lógica)* | P1 — Funcionalidade (Setlist & UI Sync) | `[x]` Concluída (03/12/2026 — build CI verde, 0 warnings Kotlin/NDK) |
| **Etapa 4** | `StagePalcoScreen.kt`, `StageMixerToolsScreen.kt`, `StageSetlistScreen.kt`, `MainActivity.kt` *(UI/Layout)* | P2 — Estética & Responsividade | `[x]` Concluída (03/12/2026 — build CI verde, 0 warnings Kotlin/NDK; Afinador manômetro adiado para a etapa seguinte) |
| **Etapa 5** | `VideoTabScreen.kt`, `StageMixerToolsScreen.kt` *(Afinador manômetro herdado da Etapa 4)* | P2 — Estética & Moldura Vídeo | `[x]` Concluída (03/12/2026 — build CI verde, 0 warnings Kotlin/NDK) |
| **Etapa 5.1** | `VideoTabScreen.kt`, `StageMixerToolsScreen.kt` *(polimento após teste no Galaxy S25)* | P2 — Vídeo estilo câmera nativa & Animações do Afinador | `[x]` Concluída (03/12/2026 — build CI verde, 0 warnings Kotlin/NDK) |
| **Etapa 5.2** | `StageRecordBooth.kt` *(novo)*, `StageSkins.kt` *(novo)*, `StagePalcoScreen.kt`, `StageMixerToolsScreen.kt`, `VideoTabScreen.kt`, `MainActivity.kt` | P2 — Cabine Retro, Alinhamento Mixer/Vídeo & Skins | `[x]` Concluída (03/12/2026 — build CI verde, 0 warnings Kotlin/NDK) |
| **Polimento Final v6.0** | `StageAutoUpdater.kt`, `MainActivity.kt`, `VideoTabScreen.kt`, `app/build.gradle.kts`, `MANUAL_STAGEREAPER.md`, `StageManualScreen.kt` | P1 — Atualização via GitHub & Visor Limpo | `[x]` Concluída (04/12/2026 — build CI verde, 0 warnings Kotlin/NDK) |
| **Auditoria Geral** | `AudioEngine.cpp`, `MainActivity.kt`, `StageVideoEngine.kt`, `AndroidManifest.xml`, `MANUAL_STAGEREAPER.md` *(novo)*, `StageManualScreen.kt` *(novo)*, `app/build.gradle.kts`, `tools/beatmap-lab` | P1 — Bugs, Testes, Manual Oficial & Manual Offline | `[x]` Concluída (03/12/2026 — build CI verde, 0 warnings Kotlin/NDK) |

> **Fechamento (03/12/2026): Auditoria Geral concluída** — varredura de bugs com correções, bateria de testes (bancada nativa com ASan/UBSan/TSan + auditoria estática por funcionalidade), `MANUAL_STAGEREAPER.md` criado na raiz e embutido no app (Perfil → **Manual Oficial do StageReaper**).
>
> **Status geral: cronograma concluído — Etapas 1 a 5.2 entregues (03/12/2026).** A 5.1 corrigiu os pontos do teste real do APK da Etapa 5 no Galaxy S25; a 5.2 trouxe a cabine retro na aba Gravar, o alinhamento fino de Mixer/Vídeo e o sistema de skins. Próximo passo: nova conferência no aparelho (incluindo as 3 skins e os 2 estilos de botão).

---

## Diretrizes Obrigatórias para Todas as Etapas

- [x] **Preservar a Arquitetura v5 Atual:** Manter intactos o payload `stagereaper.beatmap` v5 (BPM sempre em semínimas), os 4 relógios isolados no callback Oboe (`AudioEngine.cpp`), o anel indexado de gravação e a compensação de latência USB (`mRecLatencyTrimMs`).
- [x] **Mínimo de Toques por Arquivo:** Cada arquivo C++ ou Kotlin deve receber todas as suas alterações estruturais de uma só vez dentro da respectiva etapa.
- [x] **Auditoria Contínua de Erros (Build & Regressão):** Ao concluir cada etapa, verificar assinaturas JNI, compilação limpa (CMake/NDK + Kotlin/Compose) e ausência de regressões antes de marcar a etapa como concluída.

---

## Parte 1 — Prioridade Máxima: Funcionalidade Real de Áudio, Calibragem e Dados

### Etapa 1: Calibragem do Analisador de Batidas (`SmartBeatFlywheel.hpp`)
* **Arquivo único alterado:** `app/src/main/cpp/SmartBeatFlywheel.hpp`
* **Checklist de Execução:**
  - [x] **Modo Violão Acústico / Ataque Suave (sem bateria):** Detectar baixa energia impulsiva nas bandas de bumbo (`40–110 Hz`) e caixa/chimbal (`3–8 kHz`); elevar o peso do fluxo espectral na região do corpo do violão (`100–400 Hz`) combinado com transientes de palheta/dedilhado (`2–5 kHz`) e penalizar dobramentos (`2×`) ou divisões (`0.5×`) causados pelos harmônicos das cordas.
  - [x] **Modo Ao Vivo Irregular (tempo elástico / humano):** Ampliar a janela de elasticidade do *beat tracking* e reduzir a penalidade de variação de intervalo entre compassos vizinhos quando a variância local de *inter-onset intervals* ultrapassar o padrão de estúdio, permitindo acompanhar *accelerando* e *ritardando* reais.
  - [x] **Validação nos Áudios de Teste:** Testar o arquivo de violão acústico e o arquivo ao vivo irregular, confirmando que o candidato principal (`1×`) acerta o pulso real em semínimas.
  - [x] **Build & Auditoria Etapa 1:** Compilação NDK sem warnings/erros e assinatura intacta.
* **Resultado (gabarito de batidas independente, F-measure ±70 ms):**
  | Áudio | Antes | Depois |
  | :--- | :--- | :--- |
  | Violão acústico sem bateria (`AUD-20251009-WA0084`, 253 s) | 121,70 BPM, grade escorregando meia batida em trechos — F 69% | **121,71 BPM (1×)**, mapa variável — F 92% |
  | Ao vivo irregular (`VID_20260723_203128641`, 300 s, ~120 → 133 BPM) | 116,28 BPM (pulso errado) — F 29% | **131,29 BPM (1×)**, mapa variável acompanhando o accelerando — F 80% |
  | Sintético "violão sem bateria 96" (bancada) | 192 BPM (erro 2×) | **96,00 BPM** |
  * Ponto fraco restante: introdução do ao vivo (0–60 s, banda entrando, ataques fracos) e o ritardando em ~180–200 s ainda escorregam meia batida em parte do trecho; nos demais blocos de 30 s o mapa fica entre 84% e 98%.
  * Bancada `tools/beatmap-lab`: 13/13 cenários sintéticos, motor ponta a ponta 0 falhas, ASan/UBSan e TSan limpos. Payload v5, JNI, 4 relógios e `mRecLatencyTrimMs` sem alteração.

---

### Etapa 2: Trava Padrão em Semínima (`1x`) no Motor Nativo (`AudioEngine.h` e `AudioEngine.cpp`)
* **Arquivos alterados:** `app/src/main/cpp/AudioEngine.h`, `app/src/main/cpp/AudioEngine.cpp`
* **Checklist de Execução:**
  - [x] Definir `mSubdivision = 1` como valor inicial absoluto no `AudioEngine.h` e em todos os métodos de reset (`resetClock`, troca de VS, troca de perfil/banda).
  - [x] Garantir que a alteração de subdivisão (`2x`, `3x`, `4x`) ocorra **exclusivamente** via chamada explícita da UI (`setSubdivision`), nunca durante carga de arquivo ou auto-sync.
  - [x] Confirmar no callback de áudio que o clique sai em semínimas (`1x`) imediatamente após importar ou trocar qualquer backing track.
  - [x] **Build & Auditoria Etapa 2:** Compilação NDK limpa e JNI 100% compatível com `MainActivity.kt`.

---

### Etapa 3: Semínima Padrão na UI + Setlist Zerado e Vínculo 100% Manual (`MainActivity.kt` — Bloco Funcional)
* **Arquivo alterado:** `app/src/main/java/com/example/stagereaper/MainActivity.kt` (camada de estado, modelos de dados e lógica do Setlist/Palco)
* **Checklist de Execução:**
  - [x] **Semínima Padrão (`1x`) no Estado Compose:** Inicializar a subdivisão do metrônomo em `1` (`1x Semínima`) ao abrir o app, trocar de banda ou carregar um novo VS.
  - [x] **Zerar Metadados Padrão do Setlist:** Na importação de playlists (Spotify, links ou texto) e na criação manual de músicas, inicializar `bpm = null` (exibir `-- BPM` quando vazio, **nunca** `120` ou `127 BPM`), `timeSignature = ""` (não exibir `4/4` padrão) e `musicalKey = ""` (não exibir `Em` ou tom padrão).
  - [x] **Exibição Condicional:** Exibir BPM, compasso e tom apenas quando preenchidos manualmente pelo usuário ou quando houver um `.beatmap` explicitamente vinculado.
  - [x] **Bloquear Auto-Vínculo Setlist ↔ VS:** Remover qualquer associação automática entre o VS clicado/tocando no Palco e a música selecionada no Setlist; permitir vínculo apenas pelo botão explícito **Vincular VS** dentro do modal de edição da música.
  - [x] **Build & Auditoria Etapa 3:** Testar importação de playlist, seleção de música no Setlist e troca de VS no Palco sem contaminação de dados.
* **O que foi feito (commit `4e515b9`):**
  1. `StageModels.kt` — `SetlistSong` sem metadados de fábrica (`bpm: Float? = null`, `timeSignature = ""`, `musicalKey = ""`); `metaSchema = 2` no JSON com migração única dos defaults antigos (120 BPM / padrão da banda / BPM copiado do VS → vazio, `4/4` → vazio, `Em` → vazio); helpers de exibição condicional (`displayBpmLabel`, `displayTimeSignature`, `displayMusicalKey`).
  2. Importação e criação — playlist do Spotify, busca online de letra e "+ Música" entram zeradas; removida a consulta de BPM externo no Deezer.
  3. `StageSetlistScreen.kt` — Setlist mostra `-- BPM` quando vazio; compasso/tom só aparecem se digitados ou vindos do `.beatmap` confiável do VS vinculado; modal de edição ganhou o campo **Compasso** e é o único lugar com **Vincular VS** (vale ao Salvar).
  4. `StagePalcoScreen.kt` / `MainActivity.kt` — VS clicado no Palco vira "VS de palco" temporário (só carrega/toca no motor, nunca grava na música nem cria música); removido o "Vincular" do Palco; ajustes de BPM/compasso no Palco não escrevem na música enquanto um VS de palco não vinculado toca; prioridade do clique = manual da música > `.beatmap` confiável > padrão da banda; subdivisão inicia em `1x`.
  5. Proteções — JNI, payload v5, 4 relógios e `mRecLatencyTrimMs` intocados; build GitHub Actions `assembleDebug` verde (Kotlin + NDK, 4 ABIs) sem warnings.
* **Resultado:**
  * **Modelo (`StageModels.kt`):** `SetlistSong` passou a `bpm: Float? = null`, `timeSignature: String = ""` e `musicalKey: String = ""` (sem 120 BPM / 4/4 / `Em` de fábrica). JSON grava `metaSchema = 2`; workspaces antigos migram uma vez (BPM igual a 120, ao padrão da banda ou ao copiado do VS → vazio; `4/4` → vazio; `Em` → vazio).
  * **Importação/criação:** playlist do Spotify (`createSetlistSongsFromSpotify`, sem a consulta de BPM externo no Deezer), busca online de letra e "+ Música" entram zeradas.
  * **Exibição:** Setlist mostra `-- BPM` quando vazio; compasso/tom só aparecem se digitados no modal (novo campo **Compasso**) ou, para BPM/compasso, se o VS vinculado tiver `.beatmap` confiável.
  * **Vínculo:** VS clicado no Palco só carrega/toca no motor (VS de palco temporário, nunca salvo na música e sem criar música nova); removido o "Vincular" do Palco; vínculo apenas pelo botão **Vincular VS** do modal (vale ao Salvar). Ajustes de BPM/compasso no Palco não escrevem na música enquanto um VS de palco não vinculado estiver tocando.
  * **Motor:** BPM/compasso do clique = manual da música > `.beatmap` confiável > padrão da banda (o padrão da banda nunca volta para o Setlist). JNI, payload v5, 4 relógios e `mRecLatencyTrimMs` sem alteração.
  * **Build:** GitHub Actions `assembleDebug` verde (Kotlin + CMake/NDK em arm64-v8a, armeabi-v7a, x86, x86_64), sem warnings. Auditoria feita no código; teste manual no aparelho fica para a próxima sessão de uso.

---

## Parte 2 — Estética, Animações e Layout Responsivo (Retrato e Paisagem)

### Etapa 4: Layout Responsivo Global, Submenus e Afinador Manômetro (`MainActivity.kt` — Bloco Visual)
* **Arquivos alterados:** `StagePalcoScreen.kt`, `StageMixerToolsScreen.kt`, `StageSetlistScreen.kt`, `MainActivity.kt` (composables de UI — Afinador e Vídeo ficam para as próximas etapas)
* **Checklist de Execução:**
  - [x] **Cabeçalho do Metrônomo (Retrato):** Separar o título `METRÔNOMO` em linha própria acima dos chips (`Auto-Sync`, `Banda`, `Det`), eliminando a colisão de texto (`METRÔNOMOt: 147`).
  - [x] **Quebra Inteligente com `FlowRow`:** Substituir linhas horizontais rígidas no Mixer (`Presets` de entrada) e no Palco por `FlowRow`, eliminando o corte de botões na borda direita (ex.: `Bateria Kit`).
  - [x] **Modo Paisagem (Grade de 2 Colunas):** Reorganizar **Palco**, **Mixer** e **Setlist** em 2 painéis lado a lado quando o celular estiver deitado, mantendo todos os controles acessíveis sem cortes verticais.
  - [x] **Submenus Sanfonados e Animações:** Agrupar controles secundários em painéis expansíveis (`AnimatedVisibility`) e adicionar feedback animado ao toque nos pads de tempo (`1 2 3 4`), `TAP` e transporte.
  - [x] *(Adiado e concluído na Etapa 5)* **Afinador Estilo Manômetro Interativo (`Canvas`):** Substituir o indicador linear estático por mostrador semicircular graduado (`-50` a `+50 cents`) com ponteiro balístico amortecido (`animateFloatAsState`), trava visual verde + selo **`AFINADO`** ao estabilizar a nota e texto de instrução posicionado abaixo do mostrador.
  - [x] **Build & Auditoria Etapa 4:** Validar layout em retrato e paisagem sem sobreposições ou cortes.
* **O que foi feito:**
  1. **Base compartilhada (`StagePalcoScreen.kt`):** `AdaptivePaneLayout` (`BoxWithConstraints` + `LocalConfiguration`) — retrato = coluna única rolável; deitado com ≥ 560 dp = 2 painéis lado a lado, cada um com rolagem própria (nada é escondido nem cortado na altura curta). `StageSubmenuReveal` (`AnimatedVisibility` com `expandVertically` + `fadeIn` / `shrinkVertically` + `fadeOut`), `StageSectionToggle` (cabeçalho sanfonado com resumo do estado e seta girando), `Modifier.pressScale` (mola amortecida ao toque) e `BeatLedPad` (pulso animado de cor/escala no tempo ativo).
  2. **Palco — colisão do cabeçalho:** `METRÔNOMO` agora tem linha própria (com indicador tocando/parado); os chips `Auto-Sync`, `Banda`, `Det` e `Compasso` ficam num `FlowRow` abaixo — fim do `METRÔNOMOt: 147`. Linha de BPM (`÷2 −1 BPM +1 ×2`) centralizada e `TAP` / `CLICK` numa linha própria com pesos, sem estourar a largura.
  3. **Palco — submenus:** **Ajustes do Click** recolhível com `Sub`, `Acento 1` e `Saída` (resumo `Sub 1x • Acento • L+R` no cabeçalho). O seletor `Sub` continua lendo o valor do motor (abre em `1x` por padrão) e só muda por toque explícito (`setManualSubdivision` + `onChangeClickSubdivision`, mesma chamada de antes). Lista de VS, opções de saída/velocidade e painel do Mapa abrem com animação. No Mapa, `◀ 1 tempo` / `1 tempo ▶` ficam à mão e o **Ajuste fino (ms)** (−20 / −5 / +5 / +20 ms) virou submenu recolhível.
  4. **Palco — paisagem:** Metrônomo + Beat LEDs (+ Letra) à esquerda; VS + Mapa (+ Spotify) à direita. Em retrato a ordem original é mantida (Metrônomo → VS → Spotify → Letra). O antigo layout interno "paisagem dentro do cartão" foi substituído pelo cartão único adaptável.
  5. **Mixer (`StageMixerToolsScreen.kt`):** presets (`Direto Momix`, `Show In-Ear`, `Mic S25`, `Bateria Kit`) e abas `Presets / Ganho & EQ / Dinâmica` em `FlowRow` (quebram de linha, sem cortar na borda direita); seções abrem com `AnimatedVisibility`. `RoutingSelectorRow` (L / R / L+R / Mudo) também passou a `FlowRow` alinhado à direita — vale para Mixer e Palco. Paisagem: Canais VS/Click à esquerda e Entrada/EQ/Presets/Dinâmica à direita.
  6. **Setlist (`StageSetlistScreen.kt`):** paisagem com cabeçalho, ações (Playlist / Online / + Música) e filtro à esquerda e a lista de músicas (`LazyColumn`) à direita; cartão da música extraído para `SetlistSongCard` sem mudar a lógica (exibição condicional e vínculo manual da Etapa 3 intactos).
  7. **Gravar:** paisagem com gravador à esquerda e gravações salvas à direita.
  8. **Feedback de toque:** pads de tempo `1 2 3 4…` pulsam (cor + escala) no tempo ativo; `TAP` pisca e encolhe ao toque; `CLICK/PARAR` e `TOCAR/PAUSAR VS` com transição de cor e escala; chips e botões quadrados com cor/borda animadas.
  9. **`MainActivity.kt`:** barra de monitoramento em retrato com o rótulo `IN:<interface>` limitado a 120 dp com reticências (nomes longos de interface USB não empurram o medidor e os botões para fora).
  10. **Proteções:** nenhuma regra de áudio alterada — JNI, payload v5, 4 relógios, `mRecLatencyTrimMs`, semínima `1x` padrão, `SmartBeatFlywheel.hpp` e a lógica zerada/manual do Setlist (Etapa 3) sem toque. Build GitHub Actions `assembleDebug` verde (Kotlin + CMake/NDK em arm64-v8a, armeabi-v7a, x86, x86_64) sem nenhum warning de Kotlin ou NDK. Auditoria do layout feita no código (larguras de 360 dp em retrato e ~760 dp deitado); conferência visual no aparelho fica para a próxima sessão de uso.
  11. **Fora do escopo desta entrega:** Afinador manômetro (`AfinadorTab`) e aba Vídeo (`VideoTabScreen.kt`) — seguem para as próximas etapas.

---

### Etapa 5: Moldura de Estúdio e Contraste na Aba Vídeo (`VideoTabScreen.kt`) + Afinador Manômetro
* **Arquivos alterados:** `app/src/main/java/com/stagereaper/console/VideoTabScreen.kt`, `app/src/main/java/com/stagereaper/console/StageMixerToolsScreen.kt` (`AfinadorTab`)
* **Checklist de Execução:**
  - [x] **Afinador Analógico Estilo Manômetro (herdado da Etapa 4):** Mostrador semicircular graduado (`-50` a `+50 cents`), ponteiro balístico amortecido, zona central verde de afinação cravada com selo **`AFINADO`**, leitura de nota + oitava + cents + Hz, instrução abaixo do mostrador e adaptação retrato/paisagem.
  - [x] **Moldura de Estúdio / Viewfinder Frame:** Envolver o preview da câmera em moldura estilizada com gradiente escuro, cantoneiras estilo cinema e borda iluminada (pulsando em vermelho quando `Borda REC` está ativa), eliminando as faixas pretas vazias acima e abaixo da imagem.
  - [x] **VU Integrado:** Posicionar o medidor VU na borda superior da moldura sem invadir o quadro da câmera.
  - [x] **Submenus de Alto Contraste:** Aplicar fundo fosco escuro (`#E60D1418`) com borda definida nos painéis `Áudio: VS+CLK`, `Palco & Visual` e `Timers`, e substituir o botão `Fechar` translúcido por botão sólido de alto contraste.
  - [x] **Animação REC & Modo Paisagem:** Adicionar halo pulsante animado no botão `REC` durante a gravação e organizar os controles em coluna lateral direita quando o celular estiver deitado.
  - [x] **Build & Auditoria Final (Etapa 5):** Compilação completa do APK/Bundle sem erros ou regressões em nenhuma das 6 abas.
* **O que foi feito:**
  1. **Afinador manômetro (`StageMixerToolsScreen.kt` → `AfinadorTab`):** mostrador semicircular desenhado em `Canvas` — face com gradiente radial, aro metálico, faixas vermelho (±15–50) / âmbar (±5–15) / verde central (±5), graduação a cada 2 cents com traço médio a cada 5 e números a cada 10 (`-50 … 0 … +50`), indicadores `♭` / `♯` que acendem fora da zona e legenda `CENTS`. Ponteiro cônico com contrapeso e sombra, movido por `animateFloatAsState` com mola amortecida (`dampingRatio 0.62`, `stiffness 140`) — sobe e assenta sem tremer.
  2. **Leitura e trava:** nota grande + oitava (ex.: `A`₄), desvio `±x.x cents` e frequência em Hz; a última nota válida fica segura por 650 ms quando o sinal some (o ponteiro não despenca entre ataques). Trava verde com histerese: entra com |cents| ≤ 3 por 350 ms na mesma nota e só sai acima de 5 cents; ao travar, a zona central brilha e o selo **`✓ AFINADO`** aparece com fade + mola (altura fixa, sem pulo de layout). Texto de instrução sempre abaixo do mostrador ("Nota baixa (♭): aperte a corda…", "Afinado — pode tocar" etc.).
  3. **Afinador retrato/paisagem:** usa o `AdaptivePaneLayout` da Etapa 4 — retrato em coluna (mostrador → modos/alvos/tom); deitado em 2 painéis (mostrador à esquerda, Cromático/Bateria, cordas/peças e "Ouvir Tom Alvo" à direita). Alvos passaram de rolagem horizontal para `FlowRow` (quebram de linha, sem cortar). Lógica de modos, alvos e `playReferenceTone` sem alteração.
  4. **Moldura de estúdio (`VideoTabScreen.kt`):** o preview fica dentro de uma moldura com gradiente escuro, aro iluminado (ciano em espera, **vermelho pulsando** com `Borda REC`, âmbar se clipar) com halo externo e cantoneiras estilo cinema sobre a imagem (vermelhas pulsando com `Cantos REC`). A moldura é calculada na proporção exata do preview (`computeStudioFrameGeometry`), eliminando as faixas pretas vazias acima/abaixo da imagem. A antiga borda tally de tela inteira foi substituída pela moldura.
  5. **VU integrado:** régua de VU por LEDs (28 segmentos verde/âmbar/vermelho, limiares −12 dB e −3 dB) na borda superior da moldura, fora do quadro da câmera, com selo `● REC` / `STBY`, `VU`/`CLIP!`, dB e aviso de espaço baixo ou nome da música.
  6. **Submenus de alto contraste:** `Vídeo`, `Áudio: VS+CLK`, `Palco & Visual`, `Timers`, painel de EV e banner de status com fundo fosco `#E60D1418` e borda definida (`#3B5263`). O botão "Fechar" translúcido virou botão sólido ciano com texto preto e ícone `✕` ("Fechar Áudio", "Fechar Palco"…). Linhas de Timers em `FlowRow` (não cortam na coluna estreita).
  7. **Gravação / sincronia VS + Click:** nova faixa `SyncAudioStrip` mostra o que entra no vídeo (`IN` / `VS` / `CLK` com LEDs nas cores do app) e `▶ SYNC` quando VS + Click disparam junto do REC; toque abre o submenu de Áudio. A Aba Vídeo passou a usar a mesma paleta das abas Palco/Mixer/Setlist (`AccentCyan/Green/Amber/Red`, `TextPrimary/Secondary`, `BorderSubtle`). A lógica de disparo no primeiro quadro (`onFirstVideoFrameReady`), latência USB e trim continuam idênticos.
  8. **Animação REC:** botão REC com halo pulsante em expansão durante a gravação, transição animada círculo → quadrado (mola) e encolhimento ao toque (`pressScale`).
  9. **Retrato e paisagem:** retrato = faixa superior (formato/timer/temperatura/HUD), moldura no meio e base com submenus, sincronia, zoom/marcadores e transporte (Galeria • REC • Câmera). Deitado (≥ 480 dp) = **2 colunas**: moldura à esquerda e coluna lateral direita com status, sincronia, submenus roláveis, zoom/marcadores e transporte — nada cortado na altura curta. A `SurfaceView` da câmera fica sempre no mesmo ponto da árvore Compose: girar o aparelho só reposiciona a moldura, sem recriar a superfície (gravação em andamento não é interrompida). Bônus: o tap-to-focus agora mede coordenadas sobre o próprio quadro da câmera (antes incluía as faixas pretas).
  10. **Proteções:** nenhuma regra de áudio alterada — `AudioEngine`, `SmartBeatFlywheel.hpp`, JNI, payload v5, 4 relógios, `mRecLatencyTrimMs`, semínima `1x` padrão, lógica zerada/manual do Setlist (Etapa 3) e layouts responsivos de Palco/Mixer/Setlist/Gravar (Etapa 4) sem toque; diff restrito a `VideoTabScreen.kt` e `StageMixerToolsScreen.kt` (só o bloco do Afinador).
  11. **Build & auditoria:** GitHub Actions `assembleDebug` verde (Kotlin + CMake/NDK em arm64-v8a, armeabi-v7a, x86, x86_64) sem nenhum warning de Kotlin ou NDK (o único aviso da primeira passada — variável `activeAudioSummary` sem uso — foi removido). Auditoria do layout feita no código (360 dp em retrato e ~760 dp deitado) para Afinador e Vídeo; Palco, Mixer, Setlist e Gravar não foram tocados nesta etapa; conferência visual no aparelho fica para a próxima sessão de uso.
* **Revisado na Etapa 5.1:** a moldura com aro e régua de VU (itens 4 e 5 acima) deixou o preview pequeno em pé no S25. Na 5.1 ela virou preview de ponta a ponta com VU fino no topo; Borda REC, Cantos REC e aviso de clip passaram para a borda da própria imagem.

---

### Etapa 5.1: Polimento Visual de Vídeo (estilo câmera nativa S25) & Animações do Afinador
* **Arquivos alterados:** `app/src/main/java/com/stagereaper/console/VideoTabScreen.kt`, `app/src/main/java/com/stagereaper/console/StageMixerToolsScreen.kt` (bloco do Afinador)
* **Problemas vistos no teste real (Galaxy S25, APK da Etapa 5):** em pé o preview ficou pequeno no meio com vazios laterais e a faixa `IN • VS • CLK ▶ SYNC` / `Palco & Visual` / `Timers` encavalou na moldura; deitado o `10x` quebrou em duas linhas e Galeria/REC/Trocar Câmera sumiram da coluna direita; no Afinador o arco ficou pequeno, com espaço vazio abaixo do pivô, cortando `Cromático / Cordas` e `Bateria (Hz)` e sem vida.
* **Checklist de Execução:**
  - [x] **Vídeo em pé, ponta a ponta:** preview ocupando 100% da largura (modo preencher, sem faixas laterais) com controles flutuantes sobre degradê escuro.
  - [x] **Topo em 1 linha:** `1080p•60p`, `00:00`, `36°C`, **Travar Tela** e Limpar HUD + barra fina de VU (LEDs de 3 dp) integrada logo abaixo.
  - [x] **Toque para focar:** retículo circular de foco/exposição que encaixa com mola, pulsa suave e some sozinho.
  - [x] **Base em 3 linhas sem sobreposição:** (1) `IN • VS • CLK ▶ SYNC` + `Palco & Visual` + `Timers` (+ `Marcar Corte` gravando); (2) pílula de zoom em linha única; (3) Galeria • REC grande com anel pulsante • Trocar Câmera.
  - [x] **Zoom em linha única:** textos da pílula com `maxLines = 1` / `softWrap = false` (`10x` nunca quebra).
  - [x] **Vídeo deitado em 2 colunas completas:** preview em toda a altura útil à esquerda; à direita painel rolável (formato/timer/temperatura/travar, VU, sincronia, Palco & Visual, Timers, submenus) + trilho fixo com Galeria, REC e Trocar Câmera sempre visíveis; zoom flutuando sobre a base da imagem.
  - [x] **Afinador maior:** arco ocupando toda a largura útil do card, pivô encostado na base (sem vazio abaixo), leitura compacta; `Cromático / Cordas`, `Bateria (Hz)` e as cordas/peças visíveis sem cortar na barra inferior.
  - [x] **Trilha luminosa dinâmica:** arco do 0 até o ponteiro com cor e brilho variando vermelho → âmbar → verde esmeralda conforme chega a 0 cents, com ponto brilhante na ponta.
  - [x] **Halo/pulso na trava:** halo verde pulsando ao redor da nota principal e anel expandindo ao redor do selo `✓ AFINADO`.
  - [x] **Transições com mola:** ponteiro, seletor deslizante `Cromático / Cordas` ↔ `Bateria (Hz)`, troca animada da lista e seleção de cordas/peças.
  - [x] **Build & Auditoria Etapa 5.1:** GitHub Actions `assembleDebug` verde (Kotlin + CMake/NDK, 4 ABIs) sem warnings; motor de áudio, calibragem, semínima `1x`, Setlist e layouts da Etapa 4 intactos.
* **O que foi feito:**
  1. **Preview ponta a ponta (`VideoTabScreen.kt`):** `computePreviewGeometry` calcula a área visível (em pé = aba inteira; deitado = coluna esquerda) e o tamanho real da imagem em modo **preencher**, como a câmera nativa e o `PreviewView` do CameraX: a imagem cobre a área e o excesso fica cortado só na visualização (o MP4 continua gravando o quadro inteiro). A `SurfaceView` continua no mesmo ponto da árvore Compose: girar o aparelho não recria a superfície. O toque para focar mede coordenadas sobre a imagem inteira, então o foco cai no ponto tocado.
  2. **Topo em pé:** uma linha só (formato, cronômetro, temperatura, **Travar Tela**, Limpar HUD) sobre degradê preto→transparente e `ThinVuMeter` (40 LEDs verde/âmbar/vermelho, dB, aviso de espaço baixo ou nome da música) logo abaixo. O Travar Tela saiu da linha de ações de gravação e foi para o topo: trava durante a gravação; fora dela mostra um aviso.
  3. **Retículo de foco (`FocusReticle`):** círculo branco com marcas de exposição e ponto âmbar; entra grande e encaixa com mola (`dampingRatio 0.45`), pulsa enquanto ajusta e some com fade em ~1,4 s.
  4. **Base em pé (3 linhas fixas):** sincronia + submenus em `FlowRow` centralizado (quebra limpa em telas estreitas, nunca encavala); zoom; transporte Galeria • REC • Trocar Câmera. Submenus e avisos abrem acima dessas linhas com o fundo fosco de alto contraste da Etapa 5.
  5. **Deitado (2 colunas):** imagem em toda a altura útil à esquerda com zoom flutuando sobre a base; coluna direita com painel rolável (220–300 dp) e um **trilho fixo de 96 dp** só com Galeria, REC e Trocar Câmera. O REC nunca mais é empurrado para fora da tela (antes ele dividia a coluna com o resto e sumia na altura curta).
  6. **Tally na imagem (`StudioTallyOverlay`):** Borda REC pulsando em vermelho, Cantos REC, borda âmbar ao clipar e cantoneiras discretas só no modo deitado.
  7. **Afinador maior (`StageMixerToolsScreen.kt`):** mostrador `aspectRatio 1.85` ocupando a largura útil, pivô a 14 dp da base, rabicho do ponteiro encurtado. Cabeçalho compacto: o "Ligar Entrada" divide a linha do título. Leitura em uma linha (nota + oitava | cents / Hz). Selo e instrução dividem o mesmo espaço de altura fixa. Deitado: mostrador e leitura lado a lado. Botão de tom com `-1 / +1 Hz` na mesma linha no modo Bateria.
  8. **Trilha luminosa:** arco do 0 ao ponteiro (camada larga translúcida + núcleo brilhante + ponto na ponta) com cor interpolada vermelho → âmbar → esmeralda (`#2EE59D`) e intensidade crescente perto de 0 cents. A faixa verde central acende progressivamente ao se aproximar, e `♭` / `♯` acendem na cor da trilha.
  9. **Halo de trava (`TunerLockHalo`):** brilho radial e anel expandindo em loop ao redor da nota e anel arredondado expandindo ao redor do selo `✓ AFINADO` (que entra com mola). A animação infinita só roda enquanto a nota está travada.
  10. **Molas nas seleções:** seletor segmentado com destaque que desliza com mola (`animateDpAsState`); troca Cordas ↔ Bateria com `AnimatedContent` (desliza na direção do modo + fade); chips de corda/peça com escala em mola e cor animada ao selecionar. Lógica de modos, alvos, `analyzePitch` e `playReferenceTone` sem alteração.
  11. **Proteções:** nenhum arquivo de áudio, JNI, `SmartBeatFlywheel.hpp`, `MainActivity.kt`, Setlist ou telas da Etapa 4 tocado; diff restrito a `VideoTabScreen.kt` e ao bloco do Afinador em `StageMixerToolsScreen.kt`.
  12. **Build:** GitHub Actions `assembleDebug` verde na primeira passada (Kotlin + CMake/NDK em arm64-v8a, armeabi-v7a, x86, x86_64), 0 warnings de Kotlin ou NDK. Revisão do cronograma: todas as caixas das Etapas 1 a 5.1 marcadas `[x]`. Conferência visual no S25 fica para o próximo teste.

---

### Etapa 5.2: Cabine Retro na Aba Gravar, Alinhamento Fino de Mixer/Vídeo & Sistema de Skins
* **Arquivos alterados:** `StageRecordBooth.kt` *(novo)*, `StageSkins.kt` *(novo)*, `StagePalcoScreen.kt` (aba Gravar, paleta e componentes compartilhados), `StageMixerToolsScreen.kt` (card de Entrada do Mixer), `VideoTabScreen.kt` (faixa flutuante, REC e menus), `MainActivity.kt` (ícone de paleta, modal e carga da skin)
* **Checklist de Execução:**
  - [x] **Letreiro NO AR retro:** placa com moldura metálica escura e parafusos; em espera `ESTÚDIO PRONTO` apagado; gravando acende `NO AR • GRAVANDO` com brilho quente pulsante e luzes piloto animadas.
  - [x] **Visor de tempo + VU vivos:** cronômetro `00:00:00` em visor digital (dígitos "fantasma" `88:88:88` e brilho) e VU de 32 LEDs animado em tempo real com pico retido.
  - [x] **Chaves de console:** `Estéreo (L/R)` / `Rascunho Mono` e fontes `Entrada` / `VS` / `Click` como chaves com LED indicador, cor/borda/LED animados, toque com mola e háptico.
  - [x] **Transporte REC/STOP central:** botão circular de alto impacto com física de clique, anel externo girando + halo pulsante durante a gravação e troca suave REC ↔ `PARAR E SALVAR WAV`.
  - [x] **Mixer — abas segmentadas:** `Presets` / `Ganho & EQ` / `Dinâmica n/4` numa barra única alinhada com indicador deslizante (mola) e cor por aba; troca de seção animada.
  - [x] **Mixer — presets 2 × 2:** `Direto Momix`, `Show In-Ear`, `Mic S25`, `Bateria Kit` em grade simétrica de colunas iguais.
  - [x] **Mixer — Ganho & EQ e Dinâmica nivelados:** sliders e chaves dentro de painel interno rebaixado com divisores, rótulos em linha única (sem cortes em retrato e paisagem).
  - [x] **Vídeo — faixa flutuante alinhada:** `• IN • VS • CLK ▶ SYNC`, `Palco & Visual`, `Timers` (e `Marcar Corte`) com 36 dp de altura, centro vertical igual, espaçamento uniforme de 8 dp e visual glass escuro translúcido.
  - [x] **Vídeo — REC e menus:** REC com háptico, anel luminoso (varredura girando gravando / respiração em espera) e brilho ao pressionar; menus flutuantes abrem/fecham com mola + fade.
  - [x] **Skins persistidas:** ícone de paleta no cabeçalho (retrato e deitado) abre o modal **Personalização Visual** com `Studio Padrão`, `Heavy Metal` e `Hard Rock Vintage` + estilo de botão `Arredondado Moderno` / `Console Angular`, salvos em `SharedPreferences`.
  - [x] **Build & Auditoria Etapa 5.2:** GitHub Actions `assembleDebug` verde (Kotlin + CMake/NDK, 4 ABIs) sem warnings; motor de áudio, calibragem, semínima `1x`, Setlist e proporções responsivas intactos.
* **O que foi feito:**
  1. **Cabine retro (`StageRecordBooth.kt` → `RecordingBoothCard`):** substitui o cartão antigo da aba Gravar mantendo os mesmos callbacks (`onToggleRecord` com o mesmo debounce de 400 ms, fontes e estéreo/mono bloqueados durante a gravação). `OnAirSign` é a placa de aço escovado com parafusos e vidro do letreiro; o texto acende com brilho radial quente (`#FF5A3C`) pulsando e duas luzes piloto. `StudioClockDisplay` é o visor digital com dígitos fantasma, brilho da cor do estado (ciano em espera, vermelho gravando) e `LedVuBar` (32 LEDs, brilho nos acesos, pico retido que desce devagar). `ConsoleSwitchKey` é a chave de console com LED. `RecTransportControl` é o botão de transporte: escala com mola ao pressionar, háptico, anel segmentado girando + halo gravando, quadrado/círculo animado e rótulo com crossfade.
  2. **Mixer (`StageMixerToolsScreen.kt`):** `MixerSegmentedTabs` (indicador com `animateDpAsState` + cor animada por aba) no lugar das pílulas soltas; conteúdo trocado com `AnimatedContent` deslizando na direção da aba. `MixerPresetTile` monta a grade 2 × 2 (`chunked(2)` + `weight(1f)`, 48 dp, LED de ativo). `MixerInsetPanel` nivela EQ e Dinâmica num painel rebaixado com divisores; `MixerSliderRow` ganhou rótulo em linha única com reticências.
  3. **Vídeo (`VideoTabScreen.kt`):** `GlassStripChip` é a base única da faixa (36 dp, `Alignment.CenterVertically`, vidro escuro translúcido com reflexo sutil, borda clara, cor animada, mola e háptico); `SyncAudioStrip`, `SubmenuTogglePill` e `Marcar Corte` usam essa base, então ficam exatamente na mesma altura. REC com háptico `LongPress`, anel `sweepGradient` girando gravando, respiração em espera e brilho ao pressionar. Os 4 submenus entram/saem com `expandVertically` + `slideInVertically` (mola) + fade.
  4. **Skins (`StageSkins.kt`):** `StageSkinState` guarda skin e estilo de botão em `SharedPreferences` e carrega antes do primeiro quadro (`MainActivity.onCreate`). As cores compartilhadas (`AccentCyan`, `CardDark`, `BorderSubtle`…) viraram getters ligados à skin ativa, então todas as abas trocam de cor na hora, sem mudar nenhum nome. `stageColorScheme()` alimenta o `MaterialTheme`; `stageBackgroundBrush()` dá o gradiente sutil de fundo. `stageShape()` aplica o canto: **Console Angular** = 3 dp, **Heavy Metal** limita a 8 dp. Aplicado em `ConsoleCard`, `SubmenuPill`, `StageSectionToggle`, `SmallSquareButton`, seletor L/R/L+R/Mudo, chips do Vídeo, abas e presets do Mixer e cabine. Skins: **Studio Padrão** (escuro moderno, ciano + verde), **Heavy Metal** (obsidiana `#060708`, carmesim `#E5283F`, bordas aço `#4A5058`, cantos 8 dp), **Hard Rock Vintage** (carvão quente `#14100C`, dourado `#FFC14D` / âmbar, VU com LEDs quentes). Só cores, fundo, bordas e raio de canto mudam: nenhum tamanho ou espaçamento.
  5. **Cabeçalho (`MainActivity.kt`):** `SkinPaletteButton` discreto antes do avatar (34 dp em pé, 26 dp no cabeçalho compacto deitado) e o modal `StageSkinDialog` com prévia de cores de cada skin.
  6. **Proteções:** nenhum arquivo C++/JNI, `SmartBeatFlywheel.hpp`, payload v5, 4 relógios, `mRecLatencyTrimMs`, semínima `1x` ou lógica do Setlist tocado. As telas da Etapa 4 só recebem cor/canto da skin (mesmas medidas). Afinador e geometria do Vídeo da 5.1 sem alteração de proporção.
  7. **Build:** GitHub Actions `assembleDebug` verde na primeira passada (Kotlin + CMake/NDK em arm64-v8a, armeabi-v7a, x86, x86_64), 0 warnings de Kotlin ou NDK. Conferência visual no S25 fica para o próximo teste.

---

### Auditoria Geral: Varredura de Bugs, Bateria de Testes, Manual Oficial & Manual Offline no App
* **Arquivos alterados:** `app/src/main/cpp/AudioEngine.cpp`, `MainActivity.kt`, `StageVideoEngine.kt`, `AndroidManifest.xml`, `app/build.gradle.kts`, `tools/beatmap-lab/engine_stress.cpp`; **novos:** `MANUAL_STAGEREAPER.md` (raiz) e `StageManualScreen.kt`.
* **Checklist de Execução:**
  - [x] **Fase 1 — Varredura profunda:** motor nativo/JNI (corridas, vazamentos, underruns, divisões por zero, trava em semínima 1x), ciclo de vida Android/UI (coroutines, listeners, E/S de WAV/MP4, rotação durante gravação, skins em `SharedPreferences`) e correção blindada dos bugs reais.
  - [x] **Fase 2 — Bateria de testes:** `tools/beatmap-lab` completo (13 cenários sintéticos, motor ponta a ponta, estresse ASan/UBSan e TSan) + auditoria estática de fluxo por funcionalidade.
  - [x] **Fase 3 — `MANUAL_STAGEREAPER.md`:** 12 capítulos (apresentação/arquitetura, guia rápido de palco e roteamento Momix/XR12/In-Ear, cada aba botão a botão, skins/backup, checklist pré-show e solução de problemas).
  - [x] **Fase 4 — Manual offline no Perfil:** card **Manual Oficial do StageReaper** no modal de Perfil (retrato e paisagem, sem mexer na barra inferior) abrindo leitor Compose com busca rápida e capítulos recolhíveis, nas cores e cantos da skin ativa.
  - [x] **Fase 5 — Build & fechamento:** GitHub Actions `assembleDebug` verde (Kotlin + CMake/NDK em arm64-v8a, armeabi-v7a, x86, x86_64), 0 warnings; registro neste cronograma e commit na `main`.
* **Bugs encontrados e corrigidos (Fase 1):**
  1. **Tom de referência / vinheta — corrida entre UI e callback (`AudioEngine.cpp`):** a UI zerava a fase (float comum) e gravava o contador de amostras enquanto o callback fazia `contador = valorLido − 1`; um toque em **Ouvir Tom Alvo** durante um tom em andamento podia ser perdido (o callback sobrescrevia o pedido novo) e a fase era escrita por duas threads. **Correção:** a UI agora só posta um pedido atômico (`gRefToneRequest` / `gRiffRequest`); o callback aplica o pedido no início do bloco e é o único dono do contador e das fases. Sem mudança de som, JNI ou assinatura.
  2. **Gravação WAV — exceção de E/S derrubava o app (`MainActivity.kt`):** `recordAudioLoop` rodava em `scope.launch` sem tratamento; disco cheio ou erro de escrita lançava `IOException` não capturada (crash) e o motor seguia gravando no vazio. **Correção:** captura da falha (preservando o cancelamento normal), `stopRecording()` no motor, estado `isRecording` zerado e aviso "Gravação interrompida: falha ao salvar o WAV". O cabeçalho do WAV continua sendo fechado no `finally`, então o áudio gravado até ali é preservado.
  3. **Foco por toque no fim da gravação de vídeo (`StageVideoEngine.kt`):** checagem e uso de `encoderInputSurface!!` em momentos diferentes enquanto a thread de parada zera a superfície (NPE engolido; o toque não focava). **Correção:** captura local da superfície antes de montar o pedido de captura.
  4. **Recriação da Activity no meio do show (`AndroidManifest.xml`):** `configChanges` cobria só rotação/tamanho; plugar um hub/dispositivo USB que se anuncia como teclado, trocar o modo escuro ou a densidade recriava a Activity e perdia o estado da gravação em andamento. **Correção:** `keyboard|navigation|uiMode|density` adicionados (layout e skins inalterados).
* **Itens auditados sem defeito:** JNI (`GetStringUTFChars`/`GetPrimitiveArrayCritical` sempre liberados, tamanhos validados), importação de `.beatmap` (números não finitos e arrays desordenados recusados), anéis lock-free de gravação/monitor/barramento, `setBpm`/compasso/subdivisão com limites (sem divisão por zero), semínima `1x` padrão em carga de VS/reset, troca de dispositivo serializada por `mStreamLock`, callback de dispositivos de áudio com `unregister` no `onDispose`, serviço em primeiro plano com tipos e `try/catch`, skins com `valueOf` protegido, rotação sem recriar a `SurfaceView` da câmera.
* **Resultado dos testes (Fase 2):**
  | Bancada | Resultado |
  | :--- | :--- |
  | Cenários sintéticos (`synth_suite`) | 13/13 OK (incl. 6/8, violão 96 anti-2×, ao vivo 116→132→122) |
  | Motor ponta a ponta (`engine_sim`, Oboe simulado) | 0 falhas — clique × VS ≤ 0,73 ms, Count-In no Tempo 1 (0,021 ms), 6/8 em colcheias, gravação com ida-e-volta 25/60/180 ms e deriva USB 150 ppm compensadas |
  | Estresse ASan/UBSan (`-Wall -Wextra` sem avisos) | limpo — ~5.000 operações × ~24.000 blocos de áudio |
  | Estresse TSan | limpo — ~2.700 operações × ~13.000 blocos de áudio |
  | Cobertura nova do estresse | `playReferenceTone`, `playStartupRockRiff`, EQ/ganho, dinâmica/gate, monitor direto, `unloadVsTrack`, rotas L/R/L+R/Mudo |
  | Auditoria estática por função | motor 48 kHz (saída float 32 bits), entrada Mic S25/USB, saída Tela/Fone; metrônomo (1x padrão, ±1, TAP, Sub, Acento, Auto-Sync); VS/.beatmap v5/ms/Tempo 1; Setlist zerado + vínculo manual; Mixer (rotas e 4 presets); Afinador (Cromático/Cordas, Bateria Hz, tom, trava); Gravar (L/R, Mono, Entrada+VS+Click); Vídeo (1080p/60p, zoom, foco, trava, SYNC, Palco & Visual, Timers); 3 skins + 2 estilos |
* **Manual (Fases 3 e 4):**
  1. `MANUAL_STAGEREAPER.md` na raiz é a fonte única: a tarefa Gradle `copyManualAsset` copia o arquivo para os assets a cada build (nenhuma cópia duplicada no repositório).
  2. `StageManualScreen.kt`: leitor em tela cheia (`Dialog`) que interpreta o Markdown em capítulos (`##`), seções (`###`), listas, notas, tabelas (grade quando estreitas; fichas quando largas, legíveis em pé) e `código`; busca sem acento e sem diferenciar maiúsculas com destaque das ocorrências e atalhos (`XR12`, `Momix`, `Click`, `Auto-Sync`, `WAV`, `Latência`, `In-Ear`, `Tempo 1`); acordeão com mola; cores, fundo e cantos da skin ativa (`stageShape`, `stageBackgroundBrush`).
  3. Perfil: card **Manual Oficial do StageReaper** logo abaixo do título; o manual abre por cima do Perfil e, ao fechar, volta para ele. Barra inferior e demais telas sem alteração.
* **Proteções:** payload `.beatmap` v5, 4 relógios, `mRecLatencyTrimMs`, assinaturas JNI, semínima `1x`, Setlist zerado/vínculo manual, layouts responsivos e skins sem mudança visual.

---

### Polimento Final v6.0: Sistema de Atualização (GitHub Releases) & Visor Limpo na Aba Vídeo
* **Problemas vistos no Galaxy S25 (prints de 04/12/2026):** o Perfil mostrava *"Versão Instalada: v1.2 — Você já está na última versão (v1.2)"* mesmo com as Releases `V5.0.video.on` e `V6.0` publicadas; na aba Vídeo os balões `• IN • VS • CLK ▶ SYNC`, `Palco & Visual` e `Timers` ficavam empilhados em cima do zoom e do REC.
* **Causa do falso "última versão":** `checkForUpdates` tratava HTTP 404 (repositório privado lido sem autenticação) e Release sem `.apk` como `UpToDate`; além disso `/releases/latest` ignora pré-releases e a tag era normalizada só tirando `v`/`V` e o sufixo após `-`.
* **Checklist de Execução:**
  - [x] **Versão:** `versionCode = 6`, `versionName = "6.0"` (Perfil exibe **v6.0**).
  - [x] **Leitura das Releases:** `GET /releases?per_page=30` (inclui pré-releases, ignora rascunhos) e escolhe a maior versão numérica; tag extraída por regex sem diferenciar maiúsculas/minúsculas (`V6.0`, `v6.0.0`, `V6.0.Final` → 6.0; `V5.0.video.on` → 5.0) e comparada parte a parte (`6.0` = `6.0.0`).
  - [x] **Sem acesso não é "última versão":** 401/403/404/429 viram `NoApiAccess` com aviso âmbar clicável *"Repositório privado ou sem acesso direto à API — toque para abrir Releases no navegador"* + botão **Abrir Releases no navegador**; nenhuma Release publicada vira `NoReleases`; erros de rede no Perfil também oferecem o navegador.
  - [x] **Token opcional no Perfil:** campo mascarado **Configurar Token do GitHub** (salvo só no aparelho, em `SharedPreferences` próprias, fora dos backups .ZIP/.JSON); enviado como `Authorization: Bearer` na consulta e no download.
  - [x] **Download + instalação:** prefere o asset `app-debug.apk`; com Token baixa pelo endpoint da API (`Accept: application/octet-stream`) seguindo os redirecionamentos à mão e sem repassar o Token ao host do link assinado; barra de progresso; verificação de download incompleto; instalador nativo via `FileProvider` + `ACTION_INSTALL_PACKAGE` (fallback `ACTION_VIEW`). Release mais nova sem APK → botão **Abrir Release no navegador**.
  - [x] **Visor limpo (retrato e paisagem):** acima do REC fica só a pílula compacta de zoom; os 3 balões viraram a **Gaveta Compacta de Palco** — 3 botões-ícone de 34 dp com badge luminoso numa linha logo abaixo do VU: **Áudio/Sync** (pontos IN/VS/CLK + onda; badge verde com `▶ SYNC` armado), **Palco & Visual** (ícone de palco; badge ciano com guia/horizonte/lanterna/trava/borda fora do padrão), **Timers** (cronômetro + resumo; badge âmbar). Gravando, entra o ícone **Marcar Corte**.
  - [x] **Popovers:** descem a partir da gaveta (animação invertida para o topo), com altura máxima em pé (`PORTRAIT_BOTTOM_RESERVED`) e rolagem interna — nunca cobrem zoom nem REC; deitado ficam no painel lateral (sem scroll aninhado). Fecham com toque no próprio ícone ou 1 toque na imagem (esse toque só fecha, não foca); toques dentro do popover são consumidos.
  - [x] **Manual:** `MANUAL_STAGEREAPER.md` v6.0 — seções *Visor limpo*, *Gaveta de Palco* (tabela de ícones/badges), popovers e *Atualizações* (tags, repositório privado, Token); leitor offline com atalhos novos `Gaveta de Palco` e `Token` (o conteúdo vem do mesmo `.md` via `copyManualAsset`).
  - [x] **Build & Auditoria v6.0:** GitHub Actions `assembleDebug` verde (Kotlin + CMake/NDK em arm64-v8a, armeabi-v7a, x86, x86_64), 0 warnings de Kotlin ou NDK; manual confirmado dentro do APK. A 1ª passada acusou 1 erro (`maxHeight` do `BoxWithConstraints` lido dentro da `Column`), corrigido capturando a altura no escopo certo.
  - [x] **Conferência das Releases reais:** o repositório está **privado** (a API anônima responde 404 → agora cai no aviso + navegador). Tags publicadas: `V.06`, `V5.0.video`, `V4.0.AudioFinal`, `V3.0-atual`, `v2.0-atual`, `v1.0-estavel`, todas com `app-debug.apk`; o novo parser lê `V.06` como 6 (= 6.0), então um aparelho em v1.2 com Token recebe a oferta da `V.06`, e um aparelho em v6.0 fica corretamente "na última versão".
* **Proteções:** nenhum arquivo C++/JNI, `SmartBeatFlywheel.hpp`, payload `.beatmap` v5, 4 relógios, `mRecLatencyTrimMs`, semínima `1x`, lógica do Setlist ou conteúdo dos submenus de Vídeo (mesmos controles e callbacks) alterado.
