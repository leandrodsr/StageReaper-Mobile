# StageReaper-Mobile — Plano Consolidado de Finalização (Áudio, Calibragem e UI Premium)

**Objetivo deste documento:** Orientar a implementação final do **StageReaper-Mobile** em ordem estrita de prioridade — **primeiro funcionalidade real de áudio e dados**, **depois estética, animações e responsividade** — agrupando as alterações por arquivo para minimizar edições repetidas e evitar regressões.

---

## Diretrizes Obrigatórias para Todas as Etapas

1. **Preservar a Arquitetura v5 Atual:** Manter intactos o payload `stagereaper.beatmap` v5 (BPM sempre em semínimas), os 4 relógios isolados no callback Oboe (`AudioEngine.cpp`), o anel indexado de gravação e a compensação de latência USB (`mRecLatencyTrimMs`).
2. **Mínimo de Toques por Arquivo:** Cada arquivo C++ ou Kotlin deve receber todas as suas alterações estruturais de uma só vez dentro da respectiva etapa.
3. **Auditoria Contínua de Erros (Build & Regressão):** Ao concluir cada etapa, verificar imediatamente:
   * Assinaturas JNI entre `AudioEngine.cpp` e `MainActivity.kt`.
   * Compilação limpa (CMake/NDK + Kotlin/Compose), sem imports faltando, variáveis mortas ou quebra de estado.
   * Testes funcionais nos cenários críticos antes de avançar para a etapa seguinte.

---

## Parte 1 — Prioridade Máxima: Funcionalidade Real de Áudio, Calibragem e Dados

### Etapa 1: Calibragem do Analisador de Batidas (`SmartBeatFlywheel.hpp`)
* **Arquivo único alterado:** `app/src/main/cpp/SmartBeatFlywheel.hpp`
* **Objetivo:** Preparar o motor de análise offline para acertar o mapa de andamento e Tempo 1 em faixas difíceis (violão solo sem bateria e gravações ao vivo com flutuação humana de andamento).
* **Implementação:**
  1. **Modo Violão Acústico / Ataque Suave (sem bateria):**
     * Detectar baixa energia impulsiva nas bandas de bumbo (`40–110 Hz`) e caixa/chimbal (`3–8 kHz`).
     * Quando o sinal for predominantemente acústico/harmônico, elevar o peso do fluxo espectral na região de corpo do violão (`100–400 Hz`) combinado com o transiente de palheta/dedilhado (`2–5 kHz`).
     * Aplicar penalidade contra dobramento (`2×`) e divisão (`0.5×`) causados pela ressonância natural das cordas.
  2. **Modo Ao Vivo Irregular (tempo elástico / humano):**
     * Ampliar a janela de elasticidade da programação dinâmica de batidas (*beat tracking*) e reduzir a penalidade de variação de intervalo entre compassos vizinhos quando a variância local de *inter-onset intervals* ultrapassar o limiar de gravação em estúdio.
     * Permitir que o mapa variável (`variableBeatMap`) acompanhe *accelerando* e *ritardando* reais sem puxar o clique de volta para uma grade rígida.
  3. **Validação:** Rodar os dois áudios de teste do usuário (violão acústico e banda ao vivo irregular) e confirmar que o candidato principal (`1×`) acerta o pulso real em semínimas e gera mapa variável aderente.

---

### Etapa 2: Trava Padrão em Semínima (`1x`) no Motor Nativo (`AudioEngine.h` e `AudioEngine.cpp`)
* **Arquivos alterados:** `app/src/main/cpp/AudioEngine.h`, `app/src/main/cpp/AudioEngine.cpp`
* **Objetivo:** Eliminar qualquer inicialização acidental em colcheia (`2x`) ou semicolcheia (`4x`), garantindo que a contagem padrão do metrônomo seja **sempre semínima (`1x`)**.
* **Implementação:**
  1. Garantir `mSubdivision = 1` como valor inicial no `AudioEngine.h` e em todos os métodos de reset (`resetClock`, troca de VS, troca de perfil/banda).
  2. Garantir que a alteração de subdivisão (`2x`, `3x`, `4x`) ocorra **exclusivamente** por chamada explícita da UI (`setSubdivision`), nunca durante carga de arquivo ou auto-sync.
  3. Verificar se a saída de metrônomo no callback de áudio respeita `mSubdivision == 1` imediatamente após importar ou trocar qualquer backing track.

---

### Etapa 3: Semínima Padrão na UI + Setlist Zerado e Vínculo 100% Manual (`MainActivity.kt` — Bloco Funcional)
* **Arquivo alterado:** `app/src/main/java/com/example/stagereaper/MainActivity.kt` (camada de estado, modelos de dados e lógica do Setlist/Palco)
* **Objetivo:** Corrigir o comportamento de dados do Setlist e sincronizar o estado inicial do metrônomo com o C++.
* **Implementação:**
  1. **Semínima Padrão (`1x`) no Estado Compose:**
     * Inicializar o estado de subdivisão do metrônomo em `1` (`1x Semínima`) ao iniciar o app, trocar de banda ou carregar uma nova faixa no player de VS.
  2. **Zerar Todos os Metadados Padrão do Setlist:**
     * Na importação de playlists (Spotify, links ou texto) e na criação manual de músicas no Setlist, inicializar:
       * `bpm = null` (exibir `-- BPM` na lista e no Palco quando vazio, **nunca** `120 BPM` ou `127 BPM` fictício).
       * `timeSignature = ""` (não exibir `4/4` se não foi definido).
       * `musicalKey = ""` (não exibir `Em` ou qualquer tom padrão).
     * Só exibir BPM, compasso e tom se o usuário tiver preenchido manualmente na edição da música ou se houver um `.beatmap` explicitamente vinculado.
  3. **Bloquear Auto-Vínculo Entre Setlist e VS:**
     * Remover qualquer lógica que associe automaticamente o VS clicado/tocando no Palco à música selecionada no Setlist.
     * Selecionar uma música no Setlist apenas carrega suas informações (letra/deixas, link Spotify e o VS *caso já tenha sido vinculado manualmente antes*).
     * O vínculo entre uma música do Setlist e um arquivo de VS só pode acontecer dentro do modal de edição daquela música (botão explícito **Vincular VS**).

---

## Parte 2 — Estética, Animações e Layout Responsivo (Retrato e Paisagem)

### Etapa 4: Layout Responsivo Global, Submenus e Afinador Manômetro (`MainActivity.kt` — Bloco Visual)
* **Arquivo alterado:** `app/src/main/java/com/example/stagereaper/MainActivity.kt` (composables de UI)
* **Objetivo:** Adaptar o app a qualquer resolução/orientação (em pé e deitado) sem cortes ou textos encavalados, organizar controles em submenus animados e transformar o Afinador em um mostrador analógico interativo.
* **Implementação:**
  1. **Responsividade Real (`BoxWithConstraints` + Orientação):**
     * **Retrato (em pé):**
       * Corrigir o card do Metrônomo no Palco para que o título `METRÔNOMO` fique em cabeçalho próprio acima dos chips (`Auto-Sync`, `Banda`, `Det`), eliminando o encavalamento de texto (`METRÔNOMOt: 147`).
       * Substituir linhas horizontais rígidas no Mixer (`Presets` de entrada) e no Palco por `FlowRow` (quebra automática de linha), impedindo que botões como `Bateria Kit` sejam cortados na borda direita.
     * **Paisagem (deitado):**
       * Reorganizar **Palco**, **Mixer** e **Setlist** em **grade de 2 colunas lado a lado** (ex.: no Palco, Metrônomo + LEDs à esquerda e Player VS + Mapa à direita; no Mixer, Canais VS/Click à esquerda e Entrada/EQ/Presets à direita), garantindo que todos os controles caibam na altura da tela sem esconder botões importantes.
  2. **Submenus Sanfonados e Botões Interativos:**
     * Agrupar controles secundários em painéis expansíveis com `AnimatedVisibility` (Subdivisão/Acento/Saída no Metrônomo; Ajuste fino de ms no Mapa; Presets/Ganho & EQ/Dinâmica no Mixer).
     * Adicionar feedback tátil/visual animado (`animateFloatAsState` / escala ao toque) nos pads de tempo (`1 2 3 4`), botão `TAP` e botões de transporte.
  3. **Afinador Estilo Manômetro Interativo (`Canvas`):**
     * Substituir a linha reta cinza estática por um mostrador semicircular graduado de `-50` a `+50 cents` com marcações maiores a cada `10 cents` e zona alvo central iluminada (`±3 cents`).
     * Implementar **ponteiro com física de mola amortecida** (`animateFloatAsState` com `Spring.DampingRatioMediumBouncy`) que sobe e desce suavemente conforme o pitch detectado em tempo real.
     * Quando a nota estabilizar dentro da tolerância por ~350 ms, travar visualmente o ponteiro no centro, acender o arco em verde esmeralda com pulso suave e exibir o selo **`AFINADO`**.
     * Mover a instrução *"Toque uma nota ou peça da bateria"* para baixo do mostrador, deixando o arco 100% livre.

---

### Etapa 5: Moldura de Estúdio e Contraste na Aba Vídeo (`VideoTabScreen.kt`)
* **Arquivo alterado:** `app/src/main/java/com/example/stagereaper/VideoTabScreen.kt` (ou composable equivalente da aba Vídeo)
* **Objetivo:** Eliminar as faixas pretas mortas ao redor da imagem da câmera, melhorar a legibilidade dos submenus flutuantes e adaptar o viewfinder para retrato e paisagem.
* **Implementação:**
  1. **Moldura de Estúdio / Viewfinder Frame:**
     * Envolver o preview da câmera em uma moldura estilizada com fundo em gradiente escuro texturizado, borda sutil iluminada (que pulsa em vermelho quando `Borda REC` está ativa) e cantoneiras de enquadramento estilo câmera cinema, eliminando os espaços pretos vazios acima e abaixo da imagem.
     * Integrar o medidor **VU** na borda superior da moldura para não sobrepor a imagem da câmera.
  2. **Submenus de Alto Contraste:**
     * Aplicar fundo fosco escuro de alta opacidade (`#E60D1418`) com borda definida nos painéis `Áudio: VS+CLK`, `Palco & Visual` e `Timers`.
     * Trocar o estilo do botão `Fechar` por um botão sólido de alto contraste para leitura perfeita sobre qualquer cena clara ou escura.
  3. **Responsividade e Animação de Gravação:**
     * Adicionar halo pulsante animado no botão central de `REC` durante a gravação.
     * Em **paisagem**, posicionar os controles de zoom, submenus e botão `REC` em coluna lateral dedicada à direita do viewfinder, mantendo o enquadramento livre.

---

## Resumo de Execução por Arquivo

| Ordem | Arquivo(s) | Etapa | Foco |
| :--- | :--- | :--- | :--- |
| **1º** | `SmartBeatFlywheel.hpp` | Etapa 1 | Calibragem violão acústico e ao vivo irregular |
| **2º** | `AudioEngine.h` / `AudioEngine.cpp` | Etapa 2 | Trava padrão em semínima (`mSubdivision = 1`) |
| **3º** | `MainActivity.kt` *(Lógica)* | Etapa 3 | Semínima padrão na UI + Setlist zerado e vínculo manual |
| **4º** | `MainActivity.kt` *(UI/Layout)* | Etapa 4 | Layout responsivo retrato/paisagem, submenus e Afinador manômetro |
| **5º** | `VideoTabScreen.kt` | Etapa 5 | Moldura de estúdio (sem faixas pretas), submenus legíveis e paisagem |