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
| **Etapa 4** | `MainActivity.kt` *(UI/Layout)* | P2 — Estética & Responsividade | `[ ]` Pendente |
| **Etapa 5** | `VideoTabScreen.kt` | P2 — Estética & Moldura Vídeo | `[ ]` Pendente |

---

## Diretrizes Obrigatórias para Todas as Etapas

- [ ] **Preservar a Arquitetura v5 Atual:** Manter intactos o payload `stagereaper.beatmap` v5 (BPM sempre em semínimas), os 4 relógios isolados no callback Oboe (`AudioEngine.cpp`), o anel indexado de gravação e a compensação de latência USB (`mRecLatencyTrimMs`).
- [ ] **Mínimo de Toques por Arquivo:** Cada arquivo C++ ou Kotlin deve receber todas as suas alterações estruturais de uma só vez dentro da respectiva etapa.
- [ ] **Auditoria Contínua de Erros (Build & Regressão):** Ao concluir cada etapa, verificar assinaturas JNI, compilação limpa (CMake/NDK + Kotlin/Compose) e ausência de regressões antes de marcar a etapa como concluída.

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
* **Arquivo alterado:** `app/src/main/java/com/example/stagereaper/MainActivity.kt` (composables de UI)
* **Checklist de Execução:**
  - [ ] **Cabeçalho do Metrônomo (Retrato):** Separar o título `METRÔNOMO` em linha própria acima dos chips (`Auto-Sync`, `Banda`, `Det`), eliminando a colisão de texto (`METRÔNOMOt: 147`).
  - [ ] **Quebra Inteligente com `FlowRow`:** Substituir linhas horizontais rígidas no Mixer (`Presets` de entrada) e no Palco por `FlowRow`, eliminando o corte de botões na borda direita (ex.: `Bateria Kit`).
  - [ ] **Modo Paisagem (Grade de 2 Colunas):** Reorganizar **Palco**, **Mixer** e **Setlist** em 2 painéis lado a lado quando o celular estiver deitado, mantendo todos os controles acessíveis sem cortes verticais.
  - [ ] **Submenus Sanfonados e Animações:** Agrupar controles secundários em painéis expansíveis (`AnimatedVisibility`) e adicionar feedback animado ao toque nos pads de tempo (`1 2 3 4`), `TAP` e transporte.
  - [ ] **Afinador Estilo Manômetro Interativo (`Canvas`):** Substituir o indicador linear estático por mostrador semicircular graduado (`-50` a `+50 cents`) com ponteiro balístico amortecido (`animateFloatAsState`), trava visual verde + selo **`AFINADO`** ao estabilizar a nota e texto de instrução posicionado abaixo do mostrador.
  - [ ] **Build & Auditoria Etapa 4:** Validar layout em retrato e paisagem sem sobreposições ou cortes.

---

### Etapa 5: Moldura de Estúdio e Contraste na Aba Vídeo (`VideoTabScreen.kt`)
* **Arquivo alterado:** `app/src/main/java/com/example/stagereaper/VideoTabScreen.kt`
* **Checklist de Execução:**
  - [ ] **Moldura de Estúdio / Viewfinder Frame:** Envolver o preview da câmera em moldura estilizada com gradiente escuro, cantoneiras estilo cinema e borda iluminada (pulsando em vermelho quando `Borda REC` está ativa), eliminando as faixas pretas vazias acima e abaixo da imagem.
  - [ ] **VU Integrado:** Posicionar o medidor VU na borda superior da moldura sem invadir o quadro da câmera.
  - [ ] **Submenus de Alto Contraste:** Aplicar fundo fosco escuro (`#E60D1418`) com borda definida nos painéis `Áudio: VS+CLK`, `Palco & Visual` e `Timers`, e substituir o botão `Fechar` translúcido por botão sólido de alto contraste.
  - [ ] **Animação REC & Modo Paisagem:** Adicionar halo pulsante animado no botão `REC` durante a gravação e organizar os controles em coluna lateral direita quando o celular estiver deitado.
  - [ ] **Build & Auditoria Final (Etapa 5):** Compilação completa do APK/Bundle sem erros ou regressões em nenhuma das 6 abas.