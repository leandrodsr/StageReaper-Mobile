# Histórico do StageReaper-Mobile: V7.0 a V7.6 (e rodadas v6.x)

> **Arquivo congelado em 25/12/2026.** Não é a situação atual: para isso, veja `README.md` e `CRONOGRAMA_V7_ESTUDIO.md`.
>
> As duas partes abaixo são a cópia **literal e completa** do `README.md` e do `CRONOGRAMA_V7_ESTUDIO.md` como estavam na
> `main` em `2e117a2` (tag `V7.7`), antes do enxugamento. Nada foi resumido, reordenado ou corrigido, então frases como
> "sem Release", "em andamento" e "Base v6.1" valem só para a data em que foram escritas.
>
> - **Versões reais:** tabela oficial no `CRONOGRAMA_V7_ESTUDIO.md`. As v7.5, v7.5.1, v7.5.2 e v7.6.x (minúsculas) são
>   rodadas internas do PR #20, publicadas na `V7.4`. A `V7.5` (maiúscula) é o Palco em Cockpit, em `8054799`.
> - **Caminhos** citados no texto partem da raiz do repositório. Referências a "detalhes no `CRONOGRAMA_V7_ESTUDIO.md`"
>   levam à Parte 2 deste arquivo.

## Índice

- [Parte 1 — README.md da V7.7 (cópia literal)](#parte-1--readmemd-da-v77-cópia-literal)
  - [Estado atual (V7.7)](#estado-atual-v77)
  - [Versões](#versões)
  - [Modelos e SoundFonts (0 MB no Git)](#modelos-e-soundfonts-0-mb-no-git)
  - [Token dos Releases](#token-dos-releases)
  - [Perfis de desempenho](#perfis-de-desempenho)
  - [Monitor de hardware (v6.3; faixa própria e arrastável na v6.4)](#monitor-de-hardware-v63-faixa-própria-e-arrastável-na-v64)
  - [Calibragem v6.3 (transcrição)](#calibragem-v63-transcrição)
  - [Calibragem v6.4 (solos, voz, cifra)](#calibragem-v64-solos-voz-cifra)
  - [Auditoria v6.5 (gabaritos `.mid` do Kiss e do Spring, músicas inteiras)](#auditoria-v65-gabaritos-mid-do-kiss-e-do-spring-músicas-inteiras)
  - [v6.6 — sincronia e notas do arquivo final](#v66--sincronia-e-notas-do-arquivo-final)
  - [v6.7 — notas e figuras rítmicas](#v67--notas-e-figuras-rítmicas)
  - [v6.8 — memória e velocidade do MuScriptor](#v68--memória-e-velocidade-do-muscriptor)
  - [v7.0 — marco final (Estúdio offline concluído)](#v70--marco-final-estúdio-offline-concluído)
  - [v7.1 — publicada (08/12/2026; Frente 5 continua na 7.2.3 com os prints)](#v71--publicada-08122026-frente-5-continua-na-723-com-os-prints)
  - [v7.2 — Estúdio de estudo (concluída em 08/12/2026)](#v72--estúdio-de-estudo-concluída-em-08122026)
  - [v7.3 — polimento aba por aba (em andamento; sem Release até todas as abas aprovadas)](#v73--polimento-aba-por-aba-em-andamento-sem-release-até-todas-as-abas-aprovadas)
  - [V7.7 — polimento de UI, `|◄` unificado, MediaSession e telemetria (concluída em 24/12/2026)](#v77--polimento-de-ui--unificado-mediasession-e-telemetria-concluída-em-24122026)
  - [V7.5 — Palco em Cockpit + sub-abas, cadastro universal, medidor de pico e pratos do ADTOF calibrados (branch `claude/v7.5-palco-layout-adtof`)](#v75--palco-em-cockpit--sub-abas-cadastro-universal-medidor-de-pico-e-pratos-do-adtof-calibrados-branch-claudev75-palco-layout-adtof)
  - [v7.6.8 — Estúdio: rótulo pelo stem HD, grade do Palco na partitura, andamento à prova de rubato e teclado em pauta dupla (concluída — Release V7.4, PR #20 na `main`)](#v768--estúdio-rótulo-pelo-stem-hd-grade-do-palco-na-partitura-andamento-à-prova-de-rubato-e-teclado-em-pauta-dupla-concluída--release-v74-pr-20-na-main)
  - [v7.6.7 — MuScriptor em CPU fp32 e isolamento entre músicas no Estúdio (sem Release, PR #20)](#v767--muscriptor-em-cpu-fp32-e-isolamento-entre-músicas-no-estúdio-sem-release-pr-20)
  - [v7.6.6 — Estúdio: MuScriptor com RAM realista, sem corte, caches carimbados (sem Release, PR #20)](#v766--estúdio-muscriptor-com-ram-realista-sem-corte-caches-carimbados-sem-release-pr-20)
  - [v7.6.5 — Estúdio: tela acesa, stems da transcrição, MuScriptor sem desperdício e partitura na grade do Palco (sem Release, PR #20)](#v765--estúdio-tela-acesa-stems-da-transcrição-muscriptor-sem-desperdício-e-partitura-na-grade-do-palco-sem-release-pr-20)
  - [v7.6.4 — Beat This! fora da oitava do motor, validado pelo ADTOF (sem Release, PR #20)](#v764--beat-this-fora-da-oitava-do-motor-validado-pelo-adtof-sem-release-pr-20)
  - [v7.6.3 — Palco no mapa unificado mesmo com cache antigo, timeout ou análise sem resultado (sem Release, PR #20)](#v763--palco-no-mapa-unificado-mesmo-com-cache-antigo-timeout-ou-análise-sem-resultado-sem-release-pr-20)
  - [v7.6.2 — tempo certo na abertura, Tempo 1 realinhando o motor e relógio do mapa tolerante (sem Release, PR #20)](#v762--tempo-certo-na-abertura-tempo-1-realinhando-o-motor-e-relógio-do-mapa-tolerante-sem-release-pr-20)
  - [v7.6.1 — pico falso, Steady-First, 12/8 contínuo com aviso prévio e MAPA DO VS sem duplicações (sem Release, PR #20)](#v761--pico-falso-steady-first-128-contínuo-com-aviso-prévio-e-mapa-do-vs-sem-duplicações-sem-release-pr-20)
  - [v7.6 — Virada Composta audível, oitava e Tempo 1 pelo ADTOF, editor de grade com onda 3 bandas (sem Release, PR #20)](#v76--virada-composta-audível-oitava-e-tempo-1-pelo-adtof-editor-de-grade-com-onda-3-bandas-sem-release-pr-20)
  - [v7.5.2 — calibração final do Mapa Variável e Virada Composta (sem Release, PR #20)](#v752--calibração-final-do-mapa-variável-e-virada-composta-sem-release-pr-20)
  - [v7.5.1 — grade sem o 142,85: correção no motor, auto-cura e Refazer grade (sem Release, PR #20)](#v751--grade-sem-o-14285-correção-no-motor-auto-cura-e-refazer-grade-sem-release-pr-20)
  - [v7.5 — Palco na grade do Estúdio, relógio mestre e Metrônomo no padrão do Mixer (sem Release)](#v75--palco-na-grade-do-estúdio-relógio-mestre-e-metrônomo-no-padrão-do-mixer-sem-release)
  - [v7.4 — transcrição calibrada (em andamento, PR #20; sem Release)](#v74--transcrição-calibrada-em-andamento-pr-20-sem-release)
- [Parte 2 — CRONOGRAMA_V7_ESTUDIO.md da V7.7 (cópia literal)](#parte-2--cronograma_v7_estudiomd-da-v77-cópia-literal)
  - [V7.7 — CONCLUÍDA (24/12/2026)](#v77--concluída-24122026)
    - [Pendências herdadas (não bloqueiam a V7.7)](#pendências-herdadas-não-bloqueiam-a-v77)
    - [v7.8 — estabilidade, áudio e dependências](#v78--estabilidade-áudio-e-dependências)
    - [v7.8.5 — Editor de Partituras (MVP)](#v785--editor-de-partituras-mvp)
    - [v7.9 — integrações](#v79--integrações)
  - [FASE 0 — ANÁLISE CRÍTICA, PESQUISA E ARQUITETURA (OBRIGATÓRIA ANTES DE CODAR)](#fase-0--análise-crítica-pesquisa-e-arquitetura-obrigatória-antes-de-codar)
    - [Decisões aprovadas na Fase 0](#decisões-aprovadas-na-fase-0)
  - [PILARES E DECISÕES TÉCNICAS (O QUE ENTRA VS. O QUE FICA DE FORA)](#pilares-e-decisões-técnicas-o-que-entra-vs-o-que-fica-de-fora)
    - [O que ENTRA (100% Viável Offline no S25)](#o-que-entra-100-viável-offline-no-s25)
    - [O que FICA DE FORA](#o-que-fica-de-fora)
  - [ESTRATÉGIA DE ESPAÇO NO GIT E NO APK](#estratégia-de-espaço-no-git-e-no-apk)
  - [CRONOGRAMA DE PRODUÇÃO](#cronograma-de-produção)
    - [Etapa 7.1 — Portão alphaTab, Visor & Sincronia com o VS](#etapa-71--portão-alphatab-visor--sincronia-com-o-vs)
    - [Etapa 7.2 — Motor de Áudio do Estúdio](#etapa-72--motor-de-áudio-do-estúdio)
    - [Etapa 7.3 — Edição Touch, Letras & Importações Complementares](#etapa-73--edição-touch-letras--importações-complementares)
    - [Etapa 7.4 — Conversor Offline MP3/WAV → MIDI, Partitura & Cifras (concluída em 04/12/2026)](#etapa-74--conversor-offline-mp3wav--midi-partitura--cifras-concluída-em-04122026)
    - [Backlog v7.1+ (registrado, fora da v7.0 — agora planejado na Frente 6 da FASE v7.1)](#backlog-v71-registrado-fora-da-v70--agora-planejado-na-frente-6-da-fase-v71)
    - [Etapa 7.5 — Auditoria Final, Manual v7.0 & Fechamento](#etapa-75--auditoria-final-manual-v70--fechamento)
  - [FASE v7.1 — BLINDAGEM DE MOTORES, ATUALIZADOR, CAPTURA MIXADA, SETUP GENÉRICO, LAYOUT UNIVERSAL E EVOLUÇÕES DE ÁUDIO](#fase-v71--blindagem-de-motores-atualizador-captura-mixada-setup-genérico-layout-universal-e-evoluções-de-áudio)
    - [Ordem de execução proposta](#ordem-de-execução-proposta)
    - [FRENTE 1 (PRIORIDADE #1) — Blindagem estrita de motores & UI de seleção](#frente-1-prioridade-1--blindagem-estrita-de-motores--ui-de-seleção)
    - [FRENTE 2 — Atualizador automático funcional (sem conflito de assinatura)](#frente-2--atualizador-automático-funcional-sem-conflito-de-assinatura)
    - [FRENTE 3 — Captura da interface USB: `Áudio Puro` × `Áudio Mixado`](#frente-3--captura-da-interface-usb-áudio-puro--áudio-mixado)
    - [FRENTE 4 — Setup genérico + editável no Perfil](#frente-4--setup-genérico--editável-no-perfil)
    - [FRENTE 5 — Layout universal (celulares e tablets, retrato e paisagem)](#frente-5--layout-universal-celulares-e-tablets-retrato-e-paisagem)
    - [FRENTE 6 — Evoluções cirúrgicas de áudio](#frente-6--evoluções-cirúrgicas-de-áudio)
    - [Decisões que precisam do OK do usuário](#decisões-que-precisam-do-ok-do-usuário)
    - [Checklist da v7.1](#checklist-da-v71)
    - [Execução da v7.1 (07/12/2026)](#execução-da-v71-07122026)
    - [ETAPA 7.1.9 — Blindagem antes de mesclar o PR #14 (aprovada em 07/12/2026)](#etapa-719--blindagem-antes-de-mesclar-o-pr-14-aprovada-em-07122026)
  - [FASE v7.2 — ESTÚDIO DE ESTUDO (aprovada em 07/12/2026; concluída em 08/12/2026)](#fase-v72--estúdio-de-estudo-aprovada-em-07122026-concluída-em-08122026)
    - [Checklist da v7.2](#checklist-da-v72)
    - [Descartes medidos (aprovados — não voltam sem fato novo)](#descartes-medidos-aprovados--não-voltam-sem-fato-novo)
    - [7.2.1 — Mixer de stems no Estúdio](#721--mixer-de-stems-no-estúdio)
    - [7.2.2 — Recursos de estudo](#722--recursos-de-estudo)
    - [7.2.3 — Layout universal + botões e animações tela a tela](#723--layout-universal--botões-e-animações-tela-a-tela)
    - [7.2.4 — Fechamento](#724--fechamento)
  - [FASE v7.3 — POLIMENTO PROFISSIONAL & LAYOUT ABA POR ABA (aberta em 08/12/2026)](#fase-v73--polimento-profissional--layout-aba-por-aba-aberta-em-08122026)
    - [Aba 1 — Estúdio (e barra de navegação)](#aba-1--estúdio-e-barra-de-navegação)
    - [Missão crítica — sincronia Áudio/Vídeo do MP4 (aba Vídeo, aberta em 08/12/2026)](#missão-crítica--sincronia-áudiovídeo-do-mp4-aba-vídeo-aberta-em-08122026)
    - [Pacote v7.3 — Estúdio (voz, pistas) + pesca geral de áudio/vídeo (10/12/2026, branch `claude/v7.3-estudio-voz`)](#pacote-v73--estúdio-voz-pistas--pesca-geral-de-áudiovídeo-10122026-branch-claudev73-estudio-voz)
  - [FASE v7.4 — TRANSCRIÇÃO CALIBRADA (aberta em 12/12/2026, PR #20)](#fase-v74--transcrição-calibrada-aberta-em-12122026-pr-20)
    - [Bancada (`tools/transcribe-lab/v74`, arquivos protegidos só no ambiente local)](#bancada-toolstranscribe-labv74-arquivos-protegidos-só-no-ambiente-local)
    - [Arquitetura entregue](#arquitetura-entregue)
    - [alphaTab 1.6.3 → 1.8.4](#alphatab-163--184)
    - [Varredura de áudio e vídeo (antes da v7.4)](#varredura-de-áudio-e-vídeo-antes-da-v74)
    - [v7.4 — 2ª rodada: auditoria de sincronia + correções do S25 (12/12/2026)](#v74--2ª-rodada-auditoria-de-sincronia--correções-do-s25-12122026)
  - [v7.5 — Metrônomo, MAPA DO VS, relógio mestre e UI do Palco (13/12/2026)](#v75--metrônomo-mapa-do-vs-relógio-mestre-e-ui-do-palco-13122026)
    - [Etapa 1 — grade única e relógio mestre](#etapa-1--grade-única-e-relógio-mestre)
    - [Etapa 2 — compasso composto, Auto-Sync e controle manual](#etapa-2--compasso-composto-auto-sync-e-controle-manual)
    - [Etapa 3 — padrão visual do Mixer](#etapa-3--padrão-visual-do-mixer)
    - [Etapa 4 — testes e DEX](#etapa-4--testes-e-dex)
  - [v7.5.1 — correção do 142,85 no motor, auto-cura do mapa e Refazer grade (13/12/2026, PR #20)](#v751--correção-do-14285-no-motor-auto-cura-do-mapa-e-refazer-grade-13122026-pr-20)
    - [Causa raiz](#causa-raiz)
    - [Correções](#correções)
    - [Bancada (`/home/claude/bench/audit75`, arquivos protegidos só locais)](#bancada-homeclaudebenchaudit75-arquivos-protegidos-só-locais)
    - [Testes](#testes)
  - [v7.5.2 — calibração final: Mapa Variável padrão, anti-jitter do 12/8 e Virada Composta (14/12/2026, PR #20)](#v752--calibração-final-mapa-variável-padrão-anti-jitter-do-128-e-virada-composta-14122026-pr-20)
    - [Causa da oscilação](#causa-da-oscilação)
    - [O que foi calibrado](#o-que-foi-calibrado)
    - [Bancada (`/home/claude/bench/v752`, port 1:1 em `smooth.py`; arquivos protegidos só locais)](#bancada-homeclaudebenchv752-port-11-em-smoothpy-arquivos-protegidos-só-locais)
    - [Testes](#testes-1)
  - [v7.6 — Fase 2: Virada Composta audível, oitava/Tempo 1 pelo ADTOF e editor de grade (14/12/2026, PR #20)](#v76--fase-2-virada-composta-audível-oitavatempo-1-pelo-adtof-e-editor-de-grade-14122026-pr-20)
    - [1. Virada Composta (por que não se ouvia no S25)](#1-virada-composta-por-que-não-se-ouvia-no-s25)
    - [2. Oitava pelo ADTOF (`StageDrumKit.kt`: `DrumOctave`)](#2-oitava-pelo-adtof-stagedrumkitkt-drumoctave)
    - [3. Tempo 1 pela bateria (`DrumAnchor`)](#3-tempo-1-pela-bateria-drumanchor)
    - [4. MAPA DO VS limpo + editor de grade](#4-mapa-do-vs-limpo--editor-de-grade)
    - [5. Bancada das 4 músicas (`tools/transcribe-lab/v76`, áudio só local)](#5-bancada-das-4-músicas-toolstranscribe-labv76-áudio-só-local)
    - [Testes](#testes-2)
  - [v7.6.1 — implementação do que a auditoria de 14/12 comprovou (PR #20)](#v761--implementação-do-que-a-auditoria-de-1412-comprovou-pr-20)
    - [Bancada (`tools/transcribe-lab/v761/bench761.py`; áudio só local)](#bancada-toolstranscribe-labv761bench761py-áudio-só-local)
    - [O que mudou](#o-que-mudou)
    - [Auditoria (simulação, nada no app): Modo Passagem de Som + 4 barras espectrais](#auditoria-simulação-nada-no-app-modo-passagem-de-som--4-barras-espectrais)
  - [V7.5 — Palco em Cockpit + sub-abas, cadastro universal, medidor de pico e pratos do ADTOF calibrados (branch `claude/v7.5-palco-layout-adtof`)](#v75--palco-em-cockpit--sub-abas-cadastro-universal-medidor-de-pico-e-pratos-do-adtof-calibrados-branch-claudev75-palco-layout-adtof-1)
  - [v7.6.8 — Estúdio: rótulo pelo stem HD, grade do Palco na partitura, andamento à prova de rubato e teclado em pauta dupla (15/12, concluída — Release V7.4, PR #20 na `main`)](#v768--estúdio-rótulo-pelo-stem-hd-grade-do-palco-na-partitura-andamento-à-prova-de-rubato-e-teclado-em-pauta-dupla-1512-concluída--release-v74-pr-20-na-main)
  - [v7.6.7 — MuScriptor fp32 e isolamento entre músicas (15/12, PR #20)](#v767--muscriptor-fp32-e-isolamento-entre-músicas-1512-pr-20)
  - [v7.6.6 — varredura do Estúdio: MuScriptor, RAM, caches e sobras (15/12, PR #20)](#v766--varredura-do-estúdio-muscriptor-ram-caches-e-sobras-1512-pr-20)
  - [v7.6.5 — Estúdio no S25: tela, segundo plano, MuScriptor e sincronia (15/12, PR #20)](#v765--estúdio-no-s25-tela-segundo-plano-muscriptor-e-sincronia-1512-pr-20)
  - [v7.6.4 — fallback do REJECTED para o Beat This! validado pelo ADTOF (auditoria de *Abandoned*, 14/12, PR #20)](#v764--fallback-do-rejected-para-o-beat-this-validado-pelo-adtof-auditoria-de-abandoned-1412-pr-20)
    - [Diagnóstico (offline, áudio só local)](#diagnóstico-offline-áudio-só-local)
    - [Correção (Kotlin, `StageGridUnifier.rescueRejected` + `RejectRescue`)](#correção-kotlin-stagegridunifierrescuerejected--rejectrescue)
  - [v7.6.3 — mapa unificado no motor em todos os caminhos de carga (auditoria de 14/12, 16:12, PR #20)](#v763--mapa-unificado-no-motor-em-todos-os-caminhos-de-carga-auditoria-de-1412-1612-pr-20)
    - [Causa raiz do 85 que sobrou na v7.6.2](#causa-raiz-do-85-que-sobrou-na-v762)
    - [Correção (Kotlin; C++ e algoritmos de grade intactos)](#correção-kotlin-c-e-algoritmos-de-grade-intactos)
    - [Efeitos colaterais revisados](#efeitos-colaterais-revisados)
  - [v7.6.2 — correção do fluxo real do app (auditoria de 14/12 no S25, PR #20)](#v762--correção-do-fluxo-real-do-app-auditoria-de-1412-no-s25-pr-20)
    - [Causa raiz (comprovada no motor completo, `tools/beatmap-lab/clock_states_sim.cpp`)](#causa-raiz-comprovada-no-motor-completo-toolsbeatmap-labclock_states_simcpp)
    - [Correções](#correções-1)
    - [Motor completo (60 s, Auto-Sync desligado como ao abrir o app)](#motor-completo-60-s-auto-sync-desligado-como-ao-abrir-o-app)
    - [Impacto nas 4 músicas](#impacto-nas-4-músicas)
    - [Testes](#testes-3)

---

# Parte 1 — README.md da V7.7 (cópia literal)

<!-- INICIO LITERAL README.md@2e117a2 -->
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

<!-- FIM LITERAL README.md@2e117a2 -->

---

# Parte 2 — CRONOGRAMA_V7_ESTUDIO.md da V7.7 (cópia literal)

<!-- INICIO LITERAL CRONOGRAMA_V7_ESTUDIO.md@2e117a2 -->
# CRONOGRAMA V7.0 — MÓDULO ESTÚDIO OFFLINE (STAGEREAPER)

> **Versão do app:** **v7.0 — marco final** (07/12/2026; Etapa 7.5 concluída). v7.1, v7.2 e v7.3 publicadas; **V7.4 publicada (rodada v7.6.8 do Estúdio, validada no S25)**. V7.5 concluída (Palco em Cockpit + sub-abas, cadastro universal, medidor de pico e pratos do ADTOF calibrados; `main` em `8054799`). **V7.7 concluída em 24/12/2026** (polimento de UI, `|◄` unificado, MediaSession e telemetria — validada no Galaxy S25; merge `5724cd1`). Próxima: **v7.8**.  
> **Status Atual:** Base v6.1 estável na branch `main` (Motor C++ Oboe 48 kHz / 32-bit float, `.beatmap` v5, Setlist com vínculo manual, Mixer L/R, Afinador, Gravação WAV, Vídeo limpo e Manual Offline).  
> **Objetivo da v7.0:** Transformar o StageReaper em um ecossistema completo de palco + estudo offline no Galaxy S25 (`arm64-v8a` — todos os aparelhos-alvo são 64-bit), adicionando uma **7ª aba isolada (`Estúdio`)** com partituras, tablaturas, cifras, letras sincronizadas editáveis, sintetizador estilo Guitar Pro (`.sf2`), importação offline de arquivos da web e conversor local de MP3/WAV para MIDI.

---

## V7.7 — CONCLUÍDA (24/12/2026)

- Série v7.7 → v7.7.4b na branch `claude/v7.7-ui-polish` @ `fc03ceb`; merge na `main` em `5724cd1` (árvore idêntica).
- Build validado no **Galaxy S25**: CI Run `51641763970`, APK `17790179953`. 406 testes JVM + 14 nativos verdes.
- Tags: `V7.5` (em `8054799`, commit alcançável) e `V7.7` (em `5724cd1`) **ainda não publicadas** — o push de tags e
  a criação de Release são bloqueados nas sessões do Claude. Publicação manual em `docs/RELEASE_V77.md`.
- Notas completas: `docs/RELEASE_V77.md`. Auditoria técnica de fechamento: `docs/AUDIT_V77.md`.

### Pendências herdadas (não bloqueiam a V7.7)
- [ ] *A Vila* no perfil **Personalizado** — **pendente não-bloqueante**: teste físico adiado por calor ambiente
  (~38 °C). Validar em dia mais fresco e **obrigatoriamente antes do teste A/B do `onnxruntime` na v7.8**.
  **Não está validado.**
- [ ] Coletar os logs `MetronomePerf` (Click no alto-falante e no Bluetooth `WZ-BT5.0`) e `AlphaTabPerf` (entrar no
  Estúdio duas vezes).
- [ ] Conferência rápida do Afinador deitado (`StageMixerToolsScreen.kt:631`, corrigido na v7.7.4b).
- [ ] Rolagem do Setlist com o Spotify em **Prévia** (card aberto por padrão rolando junto da lista).
- [ ] **Click** da tela de bloqueio: liga só o Click no motor (sem Sync Link) — comparar com o botão do app.
- [ ] `►|` da tela de bloqueio segue `band.songs` (ordem da banda), não a ordem filtrada/buscada.
- [ ] alphaTab 1.9: exige `compileSdk 36` / `androidx.core 1.17` (hoje contornado em `app/build.gradle.kts:172`).
- [ ] Cifra por Chroma; trocas de acorde **83 vs 82**; aviso duplicado do stem de piano; faixa **8–16 kHz** de
  *Abandoned*.
- [ ] Alinhar o manual embutido (`StageManualScreen.kt`) ao `MANUAL_STAGEREAPER.md` da V7.7.

### v7.8 — estabilidade, áudio e dependências
- [ ] Loop de status de 40 ms (`MainActivity.kt:2101`): `repeatOnLifecycle(STARTED)`, ~4 Hz parado e um
  `StageTransportPoller`, **garantindo** que a MediaSession continue recebendo play/pausa/seek/fim de faixa reais
  com a tela bloqueada.
- [ ] Fatiamento do dex-guard, do menor para o maior risco: `VideoTabScreen`, `StageReaperApp`, dívida do
  Setlist/Gravar; `run$2` só junto com mudança de motor. Limpeza de código morto (`CapsuleSpec.MINI_FIRE_MIN_DP`,
  imports sem uso).
- [ ] `AudioEngine.cpp:550` (buffer fixo de 2 bursts): `LatencyTuner` com teto de 4 bursts, travado em 2 com
  monitoração IN → OUT no alto-falante/USB, + aviso de saída Bluetooth. Separar `ensureRuntime()` /
  `ensureSoundFont()` em `StudioNativeBridge.kt:28-48` (SoundFonts grandes em segundo plano).
- [ ] **`onnxruntime-android`:** versão numa propriedade do Gradle + teste A/B **`1.22.0` vs `1.32.0`** (release
  estável fixa; nunca *nightly* `1.33.dev…`) em *A Vila* e *Abandoned* — tokens, F1, tempo, grade (ms), ops
  `com.microsoft` e tamanho do APK. Revisar threads do XNNPACK em `StudioOnnx.kt` (`intra_op_num_threads = 1` no ORT,
  *spinning* desligado, threads no XNNPACK). **NNAPI** (obsoleto no Android 15) e **QNN**
  (`onnxruntime-android-qnn`) ficam **fora** desta rodada.
- [ ] **Páginas de 16 KB + `targetSdk`:** `max-page-size=16384` no `app/src/main/cpp/CMakeLists.txt` e a
  `libonnxruntime4j_jni.so` alinhada (versão pós-`1.22.0`) — exigência do Play em 01/02/2027. Validar com
  `zipalign -c -P 16 -v 4` + `readelf`. Revisar warnings de API obsoleta (`-Werror`, `TRIM_MEMORY_RUNNING_*`) ao subir
  o `targetSdk`.
- [ ] "Modo show" (trava de toque nos botões destrutivos, tela acesa só no Palco), divisores sutis e animações só de
  GPU, e testes de orçamento de altura em 3 telas (S25, tablet, dobrável).

### v7.8.5 — Editor de Partituras (MVP)
- [ ] `StudioScoreEditor*` sobre `StudioEditor.edit`: grade por compasso com cursor (nota, altura, figura, pausa),
  copiar/colar compasso ou riff, trocar cifra, nova pista, Undo/Redo, **"Original da IA" imutável + "Restaurar"**.
  Fora: arrasto livre, ligaduras, tuplets complexos, multivoz.

### v7.9 — integrações
- [ ] **Behringer XR12:** `StageOscClient` em thread própria (UDP, filas sem lock), `/xremote` a cada 9 s, começar
  só lendo meter e mute.
- [ ] **Amazfit:** validar a MediaSession no relógio; avaliar um app Zepp OS separado (BPM/compasso no pulso).
- [ ] Exportar o Setlist em PDF/texto de palco.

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
6. **APK:** `abiFilters("arm64-v8a")`, ícone em WebP. O `studio_pack.bin` foi **descartado** (SONiVOX e Basic Pitch são pequenos e o APK já é compactado). Minify/R8 fica para a 7.5 (exige regras para JNI e alphaTab) — feito na v7.0, só no release.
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
- **Modelos de stems embutidos no APK:** o separador neural (HTDemucs) é opcional e baixado sob demanda do Release (~60 MB cada pacote); nada de modelo pesado dentro do APK ou do Git.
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
- [x] **7.2.7 Ajustes pós-teste no S25:** troca de faixa sem tela preta (foto congelada da partitura até o novo desenho + `renderTracks` imediato), botões com "LED" (Solo âmbar, Mute vermelho, Loop A–B em 3 estados: apagado → A marcado → A–B ativo), `−  valor  +` na mesma linha com rótulos `Ajuste (ms)` / `Tela (ms)`, folga inferior na partitura.
- [x] **7.2.6 Build CI & Checkpoint:** Build verde na `main` (run 47368337005, sem avisos Kotlin/C++) e checkboxes marcados.

### Etapa 7.3 — Edição Touch, Letras & Importações Complementares
- [x] **7.3.1 Letras sob as notas:** sílaba por batida (`beat.lyrics` do alphaTab), edição inline com "Aplicar ▶" (avança para a próxima nota), distribuição de um trecho de letra a partir da nota selecionada e atalho "Usar letra do Setlist" (linhas de acorde removidas).
- [x] **7.3.2 Barra Rítmica & Validador de Compasso:** semibreve a fusa, ponto, tercina, pausa, inserir/apagar batida; o painel mostra "Compasso completo / Falta / Sobra".
- [x] **7.3.3 Entradas Touch:** braço interativo (corda × casa 0–24, corda aguda em cima como na TAB), grade de bateria GM (9 peças) e seletor rápido de acordes (+ acorde livre).
- [x] **7.3.4 Histórico & Exportação:** cada edição é aplicada numa cópia, exportada em `score.gp` (canônico) e recarregada — base do `Undo`/`Redo` (40 passos); exportação `.gp` e `.mid` pelo seletor do Android; `score.gp` entra no Backup `.ZIP`.
- [x] **7.3.5 Importações:** `.mid` → partitura (quantização em semicolcheia, guitarra/baixo com resolvedor de braço por programação dinâmica, bateria no canal 10), ChordPro/TXT → aba "Cifra" com transposição; navegador interno com busca automática (música + banda do Setlist), interceptação de downloads `.gp/.mid/.musicxml` e captura do texto selecionado como cifra.
- [x] **7.3.6 Build CI & Checkpoint:** Build verde na `main` (run 47384775734, sem avisos Kotlin/C++).

### Etapa 7.4 — Conversor Offline MP3/WAV → MIDI, Partitura & Cifras (concluída em 04/12/2026)
> Bancada com o VS real "Creatures of the Night" (Kiss) e o `.gp3` da mesma música:
> - **Mid/Side:** 99,5% da energia abaixo de 100 Hz está no Mid (bumbo/baixo) e 92,6% entre 100–250 Hz; o Side carrega 26–31% das médias/agudas (guitarras dobradas e pratos), mas **não** deixou os acordes mais nítidos (entropia do cromagrama 3,02 bits no Side × 3,04 no Mid × 3,03 no canal L) e o baixo no Mid ficou só 1,4 ponto mais estável. Conclusão: M/S entra como **roteamento barato** (Mid grave → baixo/bumbo; Side → pista de guitarras), não como ganho principal de precisão.
> - **Resolvedor de braço:** a primeira função de custo empatava com a escolha ingênua; com penalidade de corda pulada, preferência por formas móveis e "mesma forma de mão" entre acordes, o DP reproduz exatamente o riff do `.gp3` (E8/A10/D10 → E10/A12/D12), enquanto a escolha ingênua dá formas abertas com corda pulada. Já está no app (importação `.mid`).
> - **Andamento:** a gravação está estável em ~121,4 BPM e o `.gp3` diz 126 BPM — quantizar pela grade do arquivo erraria ~9 s no fim da música; a grade tem de vir do `.beatmap` v5.
- [x] **7.4.1 Leitura em Blocos + Mid/Side + Bandas (C++):** `StudioTranscribe.h/.cpp` lê o `vs_cache/<id>.pcm` em blocos de 1 MB, gera Centro (L+R) e Lados (L−R) a 22,05 kHz por reamostragem polifásica (Kaiser, −94% do Nyquist) e faz HPSS por mediana para a bateria. Roteamento medido: Centro → baixo/bumbo/caixa/acordes; guitarra = máximo das ativações Centro+Lados (+0,4 ponto; filtrar pelo Lado piorou e foi descartado).
- [x] **7.4.2 Importação Direta de Stems (prioritária, 0 MB):** WAV/MP3 por instrumento (vários de uma vez), papel sugerido pelo nome do arquivo (drums/bass/vocals/guitar/keys…), alinhamento automático ao VS por correlação cruzada de envelopes (precisão ±2 ms na bancada; só corrige com confiança) e cada stem vira uma faixa da partitura.
- [x] **7.4.3 Bateria & Acordes:** bumbo/caixa por classificação conjunta de bandas (35–130 Hz, 170 Hz–1 kHz, 1,8–5 kHz), chimbal/prato por 6–10 kHz com cauda, período refratário e latência por peça (medida no stem real) → Canal 10 GM (36/38/42/49). Cifras por batida do `.beatmap` a partir das ativações do Basic Pitch (cromagrama com peso no grave + Viterbi), qualidade 5/maior/menor por trecho; nomes de acorde na partitura + `cifra.txt` (aba "Cifra", com transposição).
- [x] **7.4.4 Basic Pitch por stem/banda:** ONNX Runtime 1.22 (arm64, `libonnxruntime.so` 18,2 MB no APK) com o `nmp.onnx` oficial (230 KB) baixado no build de um commit fixo e conferido por SHA-256 (0 bytes no Git). Pós-processamento portado para C++ (idêntico ao `note_creation.py`, 17× mais rápido) com nota mínima adaptada ao andamento e re-articulação por ataques nos stems isolados.
- [x] **7.4.5 Quantização no `.beatmap` v5 + Resolvedor de Braço:** tempo real → semínimas pela grade interpolada do `.beatmap` → semicolcheia → mesma montagem do importador `.mid` (resolvedor de braço por programação dinâmica). Anacruse vira deslocamento de compassos negativo; a partitura abre no modo MISTO (synth + VS) para conferência de ouvido.
- [x] **7.4.6 Separador Neural Opcional (download sob demanda):** workflow "Modelos do Estúdio" exporta o HTDemucs v4 com STFT/iSTFT fora da rede (fork MIT de sevagh/demucs.onnx) e publica no Release `models-v1`. O app baixa uma vez para `filesDir/studio_models/` (retomada + SHA-256 fixado no código; Token do GitHub do atualizador para o repositório privado), roda 100% offline, e o músico mantém um, os dois ou apaga. STFT/iSTFT, janelas de 7,8 s com 25% de sobreposição e soma triangular em C++ (`DemucsJob`), saídas da rede escritas direto em buffers nativos (sem cópia no heap Java).
- [x] **7.4.7 Build CI & Checkpoint:** build verde na `main` sem avisos Kotlin/C++ (ver resumo no fim desta etapa).

- [x] **7.4.8 Correções do teste no S25 + calibragem (04/12/2026):**
  - **Andamento `♩ = 12138999938964844` / relógio estourado / tudo embolado:** bug do alphaTab 1.6.3 em aparelho pt-BR — o exportador GP7 formata números com `DecimalFormat()` do idioma do aparelho (o ajuste de ponto decimal da biblioteca altera uma cópia e não vale), escreve `121,39` e o leitor (Locale.ROOT) lê `12138999938964844`. Reproduzido na bancada (Java, pt-BR) e corrigido em `StudioAlphaTabCompat` antes de qualquer exportação/leitura; partituras já salvas com o andamento corrompido são reparadas ao abrir. A transcrição grava andamento inteiro e o seek por toque nunca passa do fim do VS.
  - **Bateria muda e em clave de Sol:** partituras geradas (transcrição e `.mid`) agora criam a lista explícita de articulações GM da faixa (sem ela o exportador GP7 usava o kit padrão do Guitar Pro e o índice deixava de ser a nota GM) + clave neutra.
  - **Layout:** estado vazio do Estúdio com rolagem (retrato e paisagem), cabeçalho de título/artista do alphaTab oculto, Mixer com rolagem; versão do app `7.0` (versionCode 7).
  - **Calibragem (Kiss com `.gp3` + Spring Yard Zone e A Vila sem gabarito, métrica de fidelidade por croma da ressíntese):** filtro conservador de harmônicos fantasmas na guitarra/teclado (+0,6 ponto F1 exato, +2 de precisão no Kiss); re-articulação por ataques só em guitarra/teclado (no baixo piorava a fidelidade em 2–4 pontos); stems quase vazios (< 12% do RMS do stem mais forte) ignorados; pausas de até 1/8 absorvidas na TAB (bateria: até 1 tempo) para a leitura não ficar picotada.
  - **Medido e não aplicado:** ajuste local da fase da grade pelos ataques da bateria — melhora a guitarra de A Vila (+12 pontos na grade ±20 ms, gravação ao vivo com a fase oscilando ±25 ms) mas piora baixo e Spring Yard; fica para o "Recalibrar com stems" depois da v7.0.
- [x] **7.4.9 SoundFonts opcionais no Mixer (Release `soundfonts-v1`, 0 MB no Git):** "Estúdio Completo HD" = FluidR3_GM (148 MB, Frank Wen, **licença MIT** — não CC-BY) e "Rock & Metal" = GeneralUser GS 2.0.3 (32 MB, licença livre com redistribuição; overdrive/distorção, baixos e kits rock). Não existe banco GM "rock/metal" de 100–150 MB com licença de redistribuição verificável, então o pacote Rock usa o GeneralUser GS. As duas conferidas no TinySoundFont no CI (guitarras 29/30, baixo, piano e bumbo/caixa/chimbal/prato no canal 10 soando), carregadas direto do arquivo pelo C++ (sem passar pelo heap Java). Botões `.sf2` e `Padrão` mantidos.

- [x] **7.4.10 Introdução do VS preservada + comparativo de modelos (04/12/2026):**
  - **Corte da introdução:** a decodificação já guardava 100% do áudio; o corte vinha do app pular para o Tempo 1 ao carregar o VS e ao dar Play, e do Count-In começar o VS só 1 compasso antes do Tempo 1. Agora o VS carrega e toca desde 0 ms (o relógio do mapa já conta a intro/anacruse em fase); o Count-In só é usado quando não come áudio — com introdução longa, o VS toca desde 0:00 e o clique da própria intro faz a contagem. Sincronia do motor intocada.
  - **Comparativo na bancada (mesma cadeia do app, gabarito `.gp3` do Kiss + A Vila e Spring Yard Zone):**

| Candidato | Resultado | Decisão |
|---|---|---|
| **Guitab E25/E24** (MIT, áudio → TAB) no stem de guitarra distorcida do HD | notas F1 0,24–0,31, corda+casa 0,20–0,26 | **Não promovido:** Basic Pitch + filtros + resolvedor de braço dá 0,36 (feito para violão fingerstyle; distorção pesada fora do treino). Fica disponível no Release `models-v2` para um futuro modo "violão/guitarra limpa". |
| **Beat This! final0** (MIT, 22 MB INT8) | erro dos ataques até a semicolcheia: A Vila 0,232 → **0,081**; Kiss 0,130 → 0,116; Spring instável (CV 0,25) | **Promovido** como grade neural opcional com escolha automática por música (só troca quando o erro cai ≥ 25% e a rede está estável) + `grid.json` para o cursor. |
| Beat This! small0 (3,8 MB) | A Vila 0,103, Kiss 0,119 | Pior que o final0 nos dois; não usado. |
| Filtro passa-banda antes do Basic Pitch (80 Hz–5 kHz na guitarra) | F1 0,280 → **0,211** | **Rejeitado:** o modelo usa os harmônicos; o stem separado já faz o papel do filtro. Bandas por peça continuam só no detector de bateria. |
| Encaixe por tercinas | batidas com cara de tercina: Kiss 2%, A Vila 0%, Spring 8–18% com grade instável | Não promovido nesta rodada; **promovido na 7.4.11** guiado pela bateria neural. |
| ADTOF Frame_RNN (bateria) | licença **CC BY-NC-SA** (não comercial), TensorFlow + front-end madmom, sem gabarito de bateria para provar ganho | Não incluído nesta rodada; **promovido na 7.4.11** (porte PyTorch → ONNX, gabarito sintético na grade real). |
| HPPNet / PerceiverTF (baixo/teclado) | HPPNet só tem pesos de piano (MAESTRO); PerceiverTF sem pesos públicos | Não disponível. |

#### Bancada da Etapa 7.4 (04/12/2026 — VS "Creatures of the Night" + `.gp3`, mesma cadeia C++ do app)
| Teste | Resultado |
|---|---|
| Pós-processamento Basic Pitch C++ × Python oficial | 100% dos inícios iguais (±1 ms); 0,04 s × 0,68 s |
| Basic Pitch, 4 min de áudio | 2,8–3,1 s (2 threads x86) |
| Stem limpo (guitarra do `.gp3` sintetizada na grade do `.beatmap`) | F1 **0,97** (altura e semicolcheia exatas); 0,87 com a nota mínima padrão de 11 quadros |
| VS completo → guitarra (raiz por semicolcheia, classe de altura) | F1 0,32 (voz/solo/baixo vazam; palhetada abafada vira nota longa) |
| Stem de guitarra do Estúdio HD | F1 0,36 → **0,40** com re-articulação por ataques; trechos em que o `.gp3` bate com a gravação: 0,52–0,62 |
| Cifras (raiz por batida) | 55% → **68%** com Viterbi (VS); 69% com guitarra+piano+baixo do HD |
| Bateria: stem sintético na grade real | caixa 1,00 · chimbal 0,98 · bumbo 0,82 (na mixagem a caixa cai para ~0,5) |
| Bateria: stem real do HD | 95% das caixas e 82% dos bumbos a < 31 ms da semicolcheia |
| STFT/iSTFT C++ × `torch.stft` | erro relativo 1,6e-7 |
| Pacote Rápido (`htdemucs`, INT8 no transformer + FP16) | **60,8 MB** (FP32 174 MB); paridade PyTorch × ONNX FP32 53,1 dB; SDR MUSDB igual ao FP32 (bateria 7,6 · baixo 10,7 · voz 11,1 · outros 4,6 dB) |
| Pacote Estúdio HD (`htdemucs_6s`, FP16) | **59,8 MB** (FP32 115 MB); paridade 39,3 dB; SDR igual ao FP32 |
| Separação de 4 min (42 janelas de 7,8 s) | 135 s em 2 threads x86 (3,2 s/janela), pico 2,8 GB; no runner do CI 6,8–6,9 s/janela (4 threads) |

> **Tamanhos reais × estimativa:** os dois pacotes ficaram em ~60 MB (e não 83/160 MB): o HTDemucs 6s tem menos parâmetros que o de 4 fontes, e os pesos guardados em FP16/INT8 são dobrados para FP32 ao abrir a sessão — a qualidade medida é a do modelo original. Os dois rodam na mesma velocidade; a diferença entre eles é guitarra e teclado isolados no HD.
>
> **Leitura honesta da precisão:** com stem limpo o caminho notas → grade → TAB é praticamente exato; o gargalo é o áudio. Mixagem completa = rascunho (baixo, bateria e cifras primeiro); stems do Suno/DAW ou do Estúdio HD = melhor resultado. O `.gp3` de referência diverge da gravação em intro, ponte e solo, o que rebaixa o F1 global.

- [x] **7.4.11 Transcrição especialista — bateria neural + quiálteras (05/12/2026):**
  - **Bateria = ADTOF Frame_RNN** (Zehren, Alunno, Bientinesi; porte PyTorch `xavriley/ADTOF-pytorch` @ `85c192e7`), exportado para ONNX no CI (`studio-models-v3.yml`, paridade Keras-GRU × `nn.GRU` × ORT 1e-6) e publicado no Release `models-v3` (**1,8 MB**, SHA-256 `25920f29…`). Download opcional no diálogo de transcrição (seção "Bateria", com interruptor "Rede neural ADTOF ✓ / Detector por energia"); sem o pacote, o detector antigo continua.
  - Front-end idêntico ao treino em C++ (`adtofSpec`: 44,1 kHz, 100 fps, Hann 2048 simétrica, banco log do madmom 84 bandas, log10(1+x); paridade 7e-7 com o PyTorch) e `NotePeakPicking` do madmom (`adtofPeaks`) → GM canal 10 (36 bumbo, 38 caixa, 47 tons, 42 chimbal, 49 pratos), refratário 50 ms por peça e polifonia ≤ 4 (neutros no gabarito, ficam como proteção). Inferência em blocos de 26 s + 2 s de contexto (memória constante).
  - A bateria precisa de banda cheia: o stem de bateria da IA agora também é gravado em 44,1 kHz (`drums_44k.f32`, nova JNI `nativeDemucsWriteSource44k`); VS e stems importados idem (`nativeTxPcmToMono44k`). Caches antigos de stems são refeitos uma vez.
  - **Quiálteras por semínima** na partitura transcrita: cada semínima escolhe semicolcheias retas, tercinas de colcheia ou sextinas (semicolcheia suingada 0, ⅓, ½, ⅚) pelos ataques **da bateria**, com portão por música (≥ 5% das semínimas e ≥ 4). Testes JVM (`StudioTupletTest`) no CI: compassos sempre completos e nada muda sem quiálteras.
  - **Licença:** os pesos do ADTOF são **CC BY-NC-SA 4.0 (uso não comercial)** — ficam fora do APK e do Git, baixados só por escolha do usuário. Se o StageReaper for vendido, a bateria neural precisa ser desligada ou substituída.

#### Bancada da 7.4.11 (05/12/2026 — mesma cadeia do app; `tools/transcribe-lab/drums/`)
O `.gp3` do Kiss só tem Guitar I/II e Lead (nenhuma faixa de bateria ou baixo) e não houve gabarito do Spring Yard Zone; por isso o gabarito de bateria é uma levada GM tocada **na grade real** de cada música, em dois kits (GeneralUser GS, TimGM6mb), somada aos stems reais e separada de novo pelo HTDemucs HD. F1 de golpe por peça (±50 ms) e F1 de grade (semicolcheia + peça):

| Música · kit · entrada | Antes (detector por energia) | Depois (ADTOF) |
|---|---|---|
| Kiss · GeneralUser · VS completo | 0,488 (bumbo 0,19 · caixa 0,33 · tons 0 · chimbal 0,79 · pratos 0,08) | **0,991** (0,98 · 0,97 · 1,00 · 1,00 · 1,00) |
| Kiss · GeneralUser · stem HD | 0,595 | **0,989** |
| Kiss · TimGM6mb · VS completo | 0,450 | **0,968** |
| Kiss · TimGM6mb · stem HD | 0,518 | **0,946** |
| Spring Yard Zone · GeneralUser · VS completo | 0,383 | **0,985** |
| Spring Yard Zone · GeneralUser · stem HD | 0,480 | **0,984** |
| Spring Yard Zone · TimGM6mb · VS completo | 0,426 | **0,954** |
| Spring Yard Zone · TimGM6mb · stem HD | 0,498 | **0,963** |
| Levada suingada/tercinas (Spring, VS) — ritmo exato + peça | 0,488 (só 16ª) · 0,693 (+quiálteras) | 0,715 (só 16ª) · **0,989** (+quiálteras) |

| Gravação real (sem gabarito de bateria) | Antes | Depois (ADTOF) |
|---|---|---|
| Kiss — caixas nos tempos 1/2/3/4 | 98 / 113 / 99 / 122 (1.034 "caixas" espalhadas) | **11 / 111 / 12 / 116** (contratempo 2 e 4) |
| Kiss — golpes a < ¼ de semicolcheia da grade | bumbo 61% · chimbal 69% | **bumbo 99% · chimbal 99% · caixa 98%** |
| Spring — ataques que a semicolcheia reta representa | 61% (39% com erro > 0,06 semínima) | 100% com sextinas/tercinas (86 + 47 semínimas); Kiss continua 100% reto |
| Guitarra do Kiss × `.gp3` com quiálteras decididas pela guitarra | F1 exato 0,265 | 0,231 → **rejeitado**: só a bateria decide; Kiss fica idêntico (0 quiálteras) |

> **Guitarra, baixo e cifras nesta rodada:** sem mudança de modelo. Guitab continua pior na guitarra distorcida (0,24–0,31 × 0,36–0,40 do Basic Pitch + resolvedor); HPPNet só tem pesos de piano e PerceiverTF não tem pesos públicos; o passa-banda antes do Basic Pitch piorou (0,280 → 0,211). Os números do Kiss (guitarra 0,40 no stem HD, cifras 68–69%) ficam iguais; no Spring a guitarra e o baixo herdam a grade em sextinas da bateria. Baixo e Spring Yard Zone não têm gabarito — pedidos ao usuário.

- [x] **v6.1 — Bancada oficial pareada + especialistas por instrumento + perfis de desempenho (05/12/2026):**
  - **Gabaritos reais** (fora do Git): `Creatures_Of_The_Night_1_Karaoke.mid` (bateria, baixo, guitarras, melodia da voz) e `Sonic1_SpringYardZone.mid` (bateria, baixo, sax como melodia, sintetizadores como teclado; **sem guitarra**). O `Spring Yard Zone V1.1.mid` (só 7 pistas, sem baixo separado do clav) e o `.gp5` não entraram nas métricas: o `.mid` completo é o mais detalhado. Alinhamento à grade do VS: Spring com deslocamento fixo pela bateria; Kiss por DTW (croma + bateria) por compasso. Bancada em `tools/transcribe-lab/official/`.
  - **Bateria:** limiares do ADTOF calibrados por peça nos dois gabaritos — bumbo e chimbal 0,22 → 0,11 (os dois subiram nas duas músicas); caixa, tons e pratos mantidos (nenhum valor melhorou as duas).
  - **Guitarra e teclado:** HPSS (mediana 17×17, STFT 2048/512) em C++ antes do Basic Pitch; ataques continuam no stem original. Guitarra separada passa por **portão de vazamento** (stem < 10% do VS no trecho → nota removida).
  - **Voz / melodia:** **PESTO** (8,8 MB, LGPL-3.0, Release `models-v4`) + decodificador em C++ (mediana de 150 ms contra vibrato, Viterbi em semitons contra portamento picotado, notas ≥ 120 ms, respiros < 80 ms fundidos). Música instrumental (stem de voz vazio no Estúdio HD): a "Voz" vira a melodia principal lida do stem Outros.
  - **Rejeitados na bancada:** FCPE (47,8 MB; o INT8 só cai para 47,3 MB) — melhor no baixo do Spring (0,706 → 0,765) mas pior no do Kiss (0,271 → 0,16–0,19); PESTO no baixo (erra oitava: nota 0,01); trava de oitava no baixo (Spring +0,04, Kiss −0,03); re-articulação do baixo (Kiss +0,07, Spring −0,19); PESTO no áudio completo (Kiss +0,01, Spring −0,16); portão por energia no teclado (Spring 0,26 → 0,17); supressão de vazamento entre stems (custa notas reais). Nenhum EQ antes do CQT; nenhum modelo gigante.
  - **Perfis de desempenho** (`DevicePerformanceProfile`): RAM total, núcleos e SoC na primeira abertura; Automático (recomendado) ou manual em Perfil e no selo do aparelho (S25/USB → "Fluxo de Áudio & Hardware"); selo com atalho no Transcrever e no Mixer.
  - **Versão:** `v7.0` → **`v6.1`**. Versão única em `gradle.properties` (`stagereaper.versionName`), `versionCode = maior×100 + menor` (6.1 → 601), Perfil e "Verificar" leem `BuildConfig.VERSION_NAME`. Workflow `release.yml` publica `V<versão>` com o mesmo APK; **X.0 só com `marco_final`**; não sobrescreve Release existente sem `sobrescrever`.

#### Bancada oficial v6.1 (05/12/2026 — VS → HTDemucs HD → transcrição → grade do `.beatmap`)
F1 **nota** (posição ±⅛ de semínima + altura/peça) · **ritmo** (só posições). "Antes" = app 7.4.11.

| Faixa | Creatures of the Night — antes | depois | Spring Yard Zone — antes | depois |
|---|---|---|---|---|
| Bateria (nota) | 0,693 | **0,707** | 0,737 | **0,815** |
| · bumbo / caixa / chimbal | 0,673 / 0,856 / 0,728 | **0,699** / 0,856 / **0,735** | 0,979 / 0,951 / 0,617 | **0,987** / 0,951 / **0,744** |
| · tons / pratos | 0,378 / 0,265 | 0,378 / 0,265 | — / 0 (14 pratos no gabarito) | — / 0 |
| Bateria (ritmo) | 0,864 | **0,870** | 0,773 | **0,812** |
| Baixo (nota / ritmo) | 0,271 / 0,464 | 0,271 / 0,464 | 0,704 / 0,876 | 0,706 / 0,879 |
| Guitarra (nota / ritmo) | 0,229 / 0,583 | **0,264 / 0,635** | sem guitarra: 70 notas falsas | 99 notas falsas (piorou) |
| Teclado (nota / ritmo) | sem teclado: 0 notas (portão global) | 0 notas | 0,234 / 0,534 | **0,261 / 0,544** |
| Voz / melodia (nota / ritmo) | 0,080 / 0,220 | **0,093 / 0,266** | 0 / 0 (stem de voz vazio) | **0,354 / 0,567** |

| Pico de RAM por etapa (bancada x86, ORT CPU, música de 4 min) | Leve | Equilibrado | Estúdio HD |
|---|---|---|---|
| Separação HTDemucs | — (áudio completo) | ~2,4 GB (4 stems) | ~2,4 GB (6 stems) |
| Basic Pitch (lote 1/2/4) | 24 MB | 41 MB | 90 MB |
| ADTOF (janela 8/12/26 s) | 71 MB | 66 MB | 153 MB |
| PESTO (janela 8/12/12 s) | 161 MB | 134 MB | ~135 MB (26 s daria 625 MB) |
| HPSS (blocos de 512 quadros) | 88 MB | 89 MB | 89 MB |

> No Leve o pico das etapas fica ≤ 161 MB (meta < 450 MB), sem separador. A separação pesa ~2,4 GB em qualquer perfil (o app já exige 1,2 GB livres antes de começar); por isso Leve sugere o áudio completo.

- [x] **v6.2 — MuScriptor (small / medium / large) + motores por pista + Token de Release embutido (05/12/2026):**
  - **MuScriptor** (Kyutai × Mirelo; código MIT, pesos **CC BY-NC 4.0**, uso não comercial): transformer só-decodificador que lê o VS completo e escreve todas as pistas (tokens MT3). Exportador próprio (`tools/transcribe-lab/muscriptor/export_muscriptor.py`) lê o `model.safetensors` tensor a tensor e monta `cond.onnx` (mel → prefixo) + `lm.onnx` (prefill e passo no mesmo grafo, cache KV fp16 vivo no host). Workflow `studio-models-v5.yml` baixa com `HF_TOKEN`, confere a paridade com o PyTorch original e publica no Release `models-v5`.
  - **Paridade** (clipe sintético de 5 s): fp16 = 170/170 e 197/197 tokens idênticos ao PyTorch (logits ±2e-4); large dq8 = 40/40 tokens idênticos ao PyTorch fp16. Quantização escolhida na bancada: **dq8** (int8 por coluna + ativação dinâmica, só operadores padrão; 2× mais rápido que fp16 no x86). `MatMulNBits` 8 bits não roda no ORT 1.22 (só 4 bits); o q4 perdeu até 0,03 no baixo.
  - **App:** log-mel em C++ (`muscriptorMel`), cache KV num buffer direto (zero cópia), **descartado a cada bloco de 5 s**, prólogo de "tie" forçado entre blocos (prelude forcing do original) e porte do `OpenNoteTracker` (testado contra o Python). Duração das notas segurada até o próximo ataque por até 1 tempo (equivalente ao `--fill-gaps 1`).
  - **Motores por pista** no Transcrever (Bateria: ADTOF / MuScriptor / energia; Voz: PESTO / MuScriptor / Basic Pitch; Guitarra, Baixo, Teclado: MuScriptor / Basic Pitch), pré-selecionados pelo perfil: Leve = Basic Pitch + PESTO + ADTOF; Equilibrado = MuScriptor small + ADTOF; Estúdio HD = MuScriptor medium + ADTOF (large liberado como **Ultra / Experimental**, aviso de 12 GB+). Teclado fica no HPSS + Basic Pitch (ganhou do MuScriptor no Spring); voz volta ao PESTO quando o MuScriptor não ouve voz.
  - **Corte guitarra × teclado:** trecho em que teclado + outros (stems do Estúdio HD) soam ≥ 1,5 × a guitarra → a nota não é de guitarra (HPSS/Basic Pitch: Spring 271 → 79 notas falsas; MuScriptor medium: 1122 → 234; Kiss inalterado nos dois).
  - **Rejeitado:** RMVPE (362 MB; baixo Kiss 0,15 × 0,27 do Basic Pitch, melodia Spring 0,21 × 0,35 do PESTO). Ficou só no Release de teste.
  - **Token:** `secrets.RELEASE_READ_TOKEN` → `BuildConfig.GITHUB_RELEASE_TOKEN`; o Token manual do Perfil continua com prioridade (`StudioReleaseToken`, testado). Versão **6.2**.

#### Bancada oficial v6.2 (VS → transcrição → grade; F1 nota / ritmo)
| Faixa | Kiss v6.1 | small | medium | large | Spring v6.1 | small | medium | large |
|---|---|---|---|---|---|---|---|---|
| Bateria (MuScriptor) | ADTOF **0,707** / 0,870 | 0,560 / 0,741 | 0,647 / 0,858 | 0,670 / 0,851 | ADTOF 0,815 / 0,812 | 0,748 / 0,679 | **0,837** / 0,794 | 0,829 / 0,776 |
| Baixo | 0,271 / 0,464 | 0,475 / 0,679 | **0,573 / 0,817** | 0,551 / 0,795 | 0,706 / 0,879 | 0,886 / 0,916 | **0,911 / 0,946** | 0,866 / 0,945 |
| Guitarra | 0,264 / 0,635 | 0,388 / 0,734 | **0,542 / 0,914** | **0,556 / 0,917** | sem guitarra: 99 falsas | 218 falsas | 234 falsas | 217 falsas |
| Teclado | sem teclado: 0 | 0 | 0 | 0 | **0,261** / 0,544 | 0 (rotulado guitarra) | 0 | 0 |
| Voz / melodia | 0,093 / 0,266 | 0,237 / 0,314 | não ouviu voz → PESTO | **0,491 / 0,568** | **0,354** / 0,567 (PESTO) | 0 | 0 | 0 |

| Pacote (Release models-v5, dq8) | Download | Pico de RAM (bancada x86, 2 threads) | Velocidade (bancada) |
|---|---|---|---|
| MuScriptor small | 108 MB | ~310 MB | 23 ms/token (~1× tempo real) |
| MuScriptor medium | 314 MB | ~900 MB | 66 ms/token (~4× tempo real) |
| MuScriptor large · Ultra | 1,38 GB | ~2,9 GB | 221 ms/token (~15× tempo real) |

- [x] **v6.3 — Calibragem nos recortes reais + monitor de hardware (06/12/2026):**
  - **Bancada em recortes de 20 s** (para não estourar a CPU do container): Kiss 0:22–0:42 (bateria, riff e voz), Spring Yard Zone 0:08–0:28 (synth, baixo, shuffle) e A Vila 0:13–0:33 (entrada da banda). Mesma cadeia do app: HTDemucs 6s (4 janelas por recorte, ~17 s) → `.beatmap` v5 (`run_real`) × Beat This! → ADTOF / MuScriptor small e medium. Scripts em `tools/transcribe-lab/v63/`; sem gabarito `.mid` nesta rodada, então as decisões usam diagnósticos diretos (grade, stems, reataques) e os gabaritos da v6.1/v6.2.
  - **Estado do MuScriptor:** roda **uma única vez** no VS completo (não uma por stem) e a decodificação já é gulosa/determinística (`argmax`; duas execuções → 427/427 notas idênticas). Velocidade x86 2 threads: small 22 ms/token, medium 60–64 ms/token; 1 → 2 threads = só 1,53×.
  - **Entrou:**
    - **Trava de oitava do BPM** (`BpmOctaveLock`, ±15% do `.beatmap`): meio-tempo ganha as batidas do meio, tempo dobrado fica com uma sim/outra não (fase com mais ativação de Tempo 1), outras razões são rejeitadas. Medido: A Vila — Beat This! **69,8 BPM × 140,1** do `.beatmap` (razão 0,498), estável; sem a trava a grade em meio-tempo ficava a 1,5% de vencer (erro 0,086 × limite 0,085). Spring — 333 BPM instável (razão 3,3) → rejeitada. Kiss — 120,0 × 121,4 → inalterado.
    - **Velocity real da bateria (ADTOF):** pico RMS (sub-janelas de 5 ms, −10 a +40 ms do golpe) no stem de bateria 44,1 kHz, normalizado por peça (p95 → 127, 30 dB abaixo → 45). Nenhum golpe muda. Ex.: chimbal do Spring 45–127 (mediana 69, abertos × fechados) e bumbo do Kiss 94–127; antes a velocity vinha da confiança da rede (bumbo do Kiss 47–117).
    - **MuScriptor:** Skip Silence (bloco de 5 s < −45 dBFS RMS, medido só nas amostras reais, não passa pelo transformer; as notas abertas fecham na emenda — 0 blocos nas 3 músicas inteiras, é proteção para count-in/finais), teto de **4 threads** no `cond`/`lm` (Estúdio HD ia a 6), **Cancelar dentro do bloco** (a cada 16 tokens; antes só entre blocos de 5 s), extensão por pista (guitarra 36–91, baixo 23–67, voz 36–88 — 0 notas fora nos recortes, fica como proteção) e pista do MuScriptor vazia → HPSS/Basic Pitch em vez de faixa muda. O contador "bloco X de Y" e o botão Cancelar já existiam.
    - **Monitor de Hardware (HUD)** — `HardwareTelemetryMonitor.kt`: chave no Perfil; ligado, lê a cada 1,5 s (só em primeiro plano) o RSS de `/proc/self/statm`, `ActivityManager.MemoryInfo`, a CPU do app pelo delta de `/proc/self/stat` ÷ núcleos e `BatteryManager.EXTRA_TEMPERATURE`; cápsula âmbar `#FF9800` monoespaçada (10/11 sp) no topo, vermelha acima de 85%, 1 linha ↔ detalhado ao tocar, só a cápsula recebe toque. Desligado = nenhuma coroutine.
  - **Descartado com medição:**

| Proposta | Medido nos recortes | Decisão |
|---|---|---|
| Limiares absolutos do ADTOF (bumbo/caixa 0,56–0,62; chimbal/pratos 0,38–0,44) | Kiss: bumbo 59 → 19 (os 40 cortados estão 100% a < ¼ de semicolcheia da grade = golpes reais, pedal duplo); A Vila: caixa 11 → 1 (todas na grade); Spring: chimbal 81 → 7 | **Rejeitado.** Os limiares atuais (0,11/0,24/0,32/0,11/0,30, acima da média móvel) vêm dos gabaritos da v6.1. |
| Trava de *retrigger* de 50 ms no bumbo/caixa | Já existe (refratário de 50 ms por peça); pares da mesma peça a 50–90 ms: **0** no bumbo e na caixa; bumbo+caixa juntos (≤ 30 ms): 0–1 por recorte | Mantido como está. |
| Fusão de notas repetidas < 35 ms (*legato*) | Toda repetição da mesma nota vem com intervalo **0** (reataque explícito): Kiss 143/187 notas de guitarra, A Vila 425/446; intervalos entre 0 e 35 ms: **0** | **Rejeitado:** apagaria a palhetada do riff. |
| Limpeza de micro-notas < 45 ms | 1–5 por recorte, quase todas notas de acorde; isoladas ≤ 1 | Sem efeito mensurável; não entrou. |
| Trava de oitava do baixo (PESTO / passa-baixa) | Baixo do MuScriptor × energia na fundamental e uma oitava abaixo no stem de baixo: **0** suspeitas de +12 (Kiss 101, Spring 60, A Vila 9 notas); saltos isolados de oitava: 0–3 | **Rejeitado** (já tinha perdido na v6.1 com gabarito: Kiss −0,03). |
| Teclado do Estúdio HD → MuScriptor | Único gabarito de teclado (Spring, v6.2): HPSS + Basic Pitch 0,261 × MuScriptor 0,190; no recorte o MuScriptor rotula o synth como guitarra (143 de 160 notas iriam para o teclado só pelo portão de dominância) | **Mantido Basic Pitch** (regra: só com ganho medido). O MuScriptor continua selecionável na pista. |
| Afinidade de threads nos núcleos de performance | O Snapdragon 8 Elite do S25 não tem núcleos de eficiência (2 + 6 Oryon); não há API portátil no ONNX Runtime Java | Só o teto de 4 threads. |
| Transkun V2 (piano) e `soundfonts-v2` (MuseScore General, FatBoy) | Nenhum dos recortes tem piano acústico para provar ganho; URLs, SHA-256 e licenças dos `.sf2` não puderam ser conferidos deste ambiente | **Adiados para a v6.4.** |

#### Bancada v6.3 (recortes de 20 s)
| Medida | Kiss | Spring Yard Zone | A Vila |
|---|---|---|---|
| `.beatmap` (recorte / música inteira) | 121,4 / 121,4 BPM | 100,0 / 100,0 | 140,1 / 139,7 |
| Beat This! (razão, estável) | 120,0 (0,99, sim) | 333,3 (3,33, não) | **69,8 (0,50, sim)** |
| Erro da grade (0,25 = aleatório): `.beatmap` × neural | 0,107 × 0,103 | 0,231 × 0,251 | 0,113 × 0,086 (meio-tempo) → 0,121 após a trava |
| Stems vazios (< 12% do mais forte) | piano, outros | voz | piano, outros |
| ADTOF: bumbo / caixa / chimbal | 59 / 22 / 84 | 31 / 24 / 81 | 9 / 11 / 22 (+13 tons) |
| MuScriptor medium: guitarra / baixo / voz / bateria | 187 / 102 / — / 155 | 160 (synth) / 61 / — / 132 | 446 / 10 / 40 / 104 |
| MuScriptor medium: tempo do recorte (x86, 2 threads) | 102 s | 67 s | 94 s |

- [x] **v6.4 — Relatório técnico: solos, voz, cifra sincronizada, SoundFonts v2 e HUD na faixa (06/12/2026):**

#### 1. Material da bancada v6.4
| Recorte | Origem | O que testa |
|---|---|---|
| Voz a cappella 0:45–1:05 | New Divide (Linkin Park, acapella) | notas longas, vibrato, divisão rítmica; stems: voz −13 dB, resto ≤ −31 dB |
| Violão 0:20–0:40 | The Last of Us (tema) | dedilhado limpo; o HTDemucs manda os bordões do violão para o stem de **baixo** (−23 dB) |
| Guitarra elétrica 0:00–0:04,6 | anexo inteiro (só 4,6 s) | notas agudas e nota longa final com vibrato |
| Violão/guitarra **na mistura** | o recorte limpo + bateria/baixo/voz do recorte do Kiss, no nível da guitarra do Kiss | o mesmo instrumento soterrado na mixagem (referência = MuScriptor no instrumento limpo) |
| **Solo sintético com gabarito** | GeneralUser GS no TinySoundFont, 100 BPM, overdrive com pitch wheel: 18 notas, 3 bends (½, 1, 1½ tom) e 7 vibratos (±45 cents, 5,5 Hz) sobre bateria + baixo | F1 exato de notas e das marcações |
| **Canto sintético com gabarito** | "Voice Oohs" com vibrato ±50 cents/5,5 Hz em 12 de 14 notas longas, sobre bateria + baixo | F1 exato e quanto o vibrato picota a nota |
| Kiss, Spring Yard Zone, A Vila | recortes de 20 s da v6.3 | regressão do que já funcionava |

O **solo de piano não chegou** nos anexos (vieram 3 arquivos), então o Transkun V2 não pôde ser validado. Scripts: `tools/transcribe-lab/v64/` (cenas sintéticas, avaliação, bends/vibrato). F1 = início ±50 ms + mesma altura; "com fim" exige também o fim a ±max(50 ms, 20% da nota); "notas por nota longa" = quantas notas a transcrição pôs em cada nota ≥ 1 s do gabarito (1,0 = sem picotar).

#### 2. Guitarra: MuScriptor no stem isolado (Estúdio HD) — **entrou**
| Teste | MuScriptor no VS completo (v6.3) | MuScriptor no stem de guitarra (v6.4) |
|---|---|---|
| Solo sintético (gabarito) | F1 0,361 · com fim 0,250 · **4,2 notas por nota longa** | **F1 0,541 · com fim 0,378 · 1,7** |
| Violão na mistura (ref. = violão limpo) | 0,196 · com fim 0,070 | **0,352 · 0,139** |
| Guitarra elétrica na mistura | 0,610 · com fim 0,407 | **0,756 · 0,622** |
| Spring Yard Zone (sem guitarra) | 160 notas falsas (synth rotulado guitarra) | **0** |
| Kiss (sem gabarito nesta rodada) | 187 notas | 161 notas (concordância 0,684 com o VS) |

- Como funciona: no Estúdio HD, depois da passada no VS (baixo, bateria e o resto), o MuScriptor roda **de novo só no stem `guitar` do HTDemucs 6s**, com Skip Silence em **−52 dB** (stem limpo); as notas de guitarra do stem substituem as do VS. O portão de dominância (teclado/outros) continua valendo.
- **Fusão de notas sustentadas < 60 ms: descartada** — 0 casos em todos os recortes e nas cenas sintéticas (o modelo já emite a nota longa inteira ou reataca com intervalo zero).
- Custo: uma passada extra do MuScriptor nos trechos com guitarra (~1× o tempo do VS no medium; blocos mudos do stem são pulados).

#### 3. Bends e vibrato pelo PESTO — **entrou**
- `GuitarExpression` (Kotlin, mesmo algoritmo da bancada): f0 do PESTO no stem de guitarra, só em notas monofônicas ≥ 150 ms; **vibrato** = oscilação 3–8 Hz, ±20–100 cents, ≥ 2 ciclos (testado primeiro); **bend** = sobe ≥ 80 cents e fica ≥ 60 ms → ½, 1 ou 1½ tom. Vira efeito nativo do alphaTab (bend com pontos em quartos de tom; vibrato "Slight") na partitura e na TAB.
- A faixa pedida (4–7 Hz, ±25–65 cents) foi alargada: a guitarra real do anexo vibra a **4,7 Hz e ±70 cents**, e com a regra antiga essa nota virava um "bend de 1½ tom" falso.

| Teste | Bends | Vibratos | Falsos |
|---|---|---|---|
| Solo sintético limpo | 3/3 (tamanho certo 3/3) | 7/7 | 0 |
| Solo sintético na mistura (stem) | 3/3 (3/3) | 7/7 | 0 |
| Guitarra elétrica real | — | 1 (nota longa final, ±70 cents, 4,7 Hz) | — |
| Violão / Kiss / A Vila | — | — | 0 em 10 / 2 / 0 notas monofônicas |

#### 4. Voz — **PESTO no Estúdio HD** (o decodificador da v6.3 fica como está)
| Teste | MuScriptor | PESTO v6.3 (mediana 150 ms) | + mediana 120 ms | + gate −42 dB | + grade 1/16 |
|---|---|---|---|---|---|
| Canto sintético (gabarito) | VS: **0 notas**; stem de voz: 0,875 · com fim **0,375** · 1,5 notas/nota longa | **0,963 · 0,815 · 1,08** | 0,963 · 0,815 · 1,08 | igual | 0,963 · 0,815 · 1,0 |
| New Divide a cappella | **0 notas** (no mix e no stem) | 31 notas · 0 curtas · 7 trocas de ±1 semitom coladas · mediana 409 ms | 36 notas (picota mais) | igual (stem limpo) | 31 · 1 curta · 8 trocas |
| A Vila (concordância com o f0) | medium 40 notas, **74%** no tom cantado | 34 notas, **88%** | — | — | — |
| Kiss (recorte) | 0 notas | 28 notas | — | — | — |

- Decisão: no **Estúdio HD** a Voz passa a ser pré-selecionada no **PESTO sobre o stem `vocals`** (o MuScriptor medium não ouviu voz no Kiss inteiro da v6.2, nem no recorte, nem no Spring, nem na voz a cappella, e picou as notas longas do canto sintético). O **Equilibrado** segue com o MuScriptor small na voz (no gabarito do Kiss inteiro ele fez 0,237 × 0,093 do PESTO), com a volta automática ao PESTO quando não ouve voz.
- Mediana de 120 ms, gate de −42 dB e quantização na grade **não melhoraram** (a mediana menor picotou mais; o gate não muda nada num stem limpo; a grade só trocou uma nota de lugar) → descartados. O usuário continua podendo escolher MuScriptor na pista.

#### 5. Bateria — chimbal: **descartado com medição** (bumbo/caixa intactos)
| Recorte | Chimbal v6.3 (limiar 0,11, 50 ms) | Limiar 0,36 | Retrigger 45 ms |
|---|---|---|---|
| Kiss | 84 | 69 (−15, 93% na grade = golpes reais) | 84 (+0) |
| Spring Yard Zone | 81 | 15 (−66) | 81 (+0) |
| A Vila | 22 | 4 (−18, 100% na grade) | 22 (+0) |

O limiar do app é **acima da média móvel** (0,11 já é o mais sensível dos cinco); 0,34–0,38 cortaria a condução em vez de recuperá-la. O refratário de 45 ms não acrescentou nenhum golpe (o ADTOF trabalha em quadros de 10 ms e os pares de chimbal a 45–50 ms não existem nos recortes).

#### 6. Cifra estilo Cifra Club — **entrou**
- **Harmonia pelo baixo** (`CifraHarmony`): por meio-compasso, o acorde da maioria das batidas (some o "pisca" de 1 batida); baixo transcrito na 3ª/5ª de acorde maior/menor → inversão (C/E, Am/E); baixo na fundamental do acorde anterior segura o acorde num trecho sem leitura; power chord não ganha barra. O relatório da transcrição mostra as trocas antes → depois. Sem gabarito de acordes nesta rodada: a regra é conservadora e coberta por testes JVM.
- **Linha do tempo** (`cifra_sync.json` ao lado do `cifra.txt`): trocas de acorde em segundos do VS, início dos compassos e blocos de voz (notas da Voz juntadas com respiro < 1,2 s). Cifra importada/colada apaga a linha do tempo antiga.
- **Tela**: acordes em laranja sobre a letra (monoespaçada), **acorde atual destacado** em âmbar e **rolagem automática** pelo playhead do VS (botão "Seguir" liga/desliga). A letra vem da música no **Setlist**: LRC sincronizado usa os próprios tempos (+ ajuste de atraso da letra); letra simples é distribuída pelos blocos de voz, proporcional ao tamanho de cada linha. Trechos sem letra viram linhas só de acordes, de 2 em 2 compassos. Transposição (Tom ±) vale para tudo. Cifra antiga (sem linha do tempo) continua na tela de texto de sempre.
- **Whisper (letra automática): adiado para a v6.5.** `whisper-base` são 74 M parâmetros (codificador + decodificador autorregressivo + tokenizador BPE + front-end mel próprio); em voz cantada com distorção a taxa de erro é alta e não há gabarito de letra na bancada para medir. A letra do Setlist (digitada, colada ou do LRCLIB) já alimenta a cifra.

#### 7. Transkun V2 (piano) — **adiado para a v6.5**
O pacote existe (`TuesdayCrowd/transkun-onnx`, MIT): `transkun.onnx` 53 MB + `transkun-heads.onnx` 3,4 MB, front-end de 44,1 kHz (janelas de 4096, salto de 1024, 6 janelas, `freq2mels`) e decodificador **semi-CRF Viterbi fora do grafo**, em segmentos de 16 s com 8 s de sobreposição. A saída `S` é [T, T, 90]: num segmento de 16 s (T ≈ 690) são ~171 MB por segmento. Faltou o **solo de piano** para provar ganho sobre o HPSS + Basic Pitch (regra: só entra com ganho medido). Com o áudio, o próximo passo é portar o front-end e o Viterbi para C++ e medir no piano e no Spring.

#### 8. SoundFonts v2 — **entrou**
Workflow `publish-assets.yml` (GitHub Actions, com internet) baixa, confere no TinySoundFont (o mesmo do app), mede RAM e publica na tag `soundfonts-v2`; o app lista os dois no seletor `.sf2` do Mixer, com download sob demanda e SHA-256 fixado:

| Banco | Licença | Tamanho | SHA-256 | Presets | Pico de RAM (TinySoundFont) |
|---|---|---|---|---|---|
| `MuseScore_General.sf2` | MIT | 215,6 MB | `ee51d2c4…8b9bf3` | 309 | ~427 MB |
| `FatBoy-v0.786.sf2` | CC BY-SA 3.0 | 330,5 MB | `8aac3471…89307e` | 281 | ~651 MB |

No perfil Leve os dois mostram o aviso "pesado para o perfil Leve".

#### 9. Monitor de hardware (HUD) — **entrou**
A cápsula saiu de cima do nome da banda: agora fica numa **faixa fina dedicada logo abaixo da barra superior** (ocupa o próprio espaço, não cobre texto nem botão). **Segurar e arrastar** solta a cápsula para qualquer ponto da tela (posição salva); **toque duplo** devolve à faixa; toque simples alterna 1 linha ↔ detalhe. Continua com uma única leitura a cada 1,5 s e 0% de CPU desligado.

#### 10. Antes (v6.3) × Depois (v6.4)
| Item | v6.3 | v6.4 |
|---|---|---|
| Guitarra no Estúdio HD | MuScriptor só no VS | 2ª passada no stem de guitarra: solo sintético F1 0,361 → **0,541**; violão na mistura 0,196 → **0,352**; guitarra na mistura 0,610 → **0,756**; Spring 160 → **0** notas falsas |
| Notas longas da guitarra | 4,2 notas por nota longa (solo sintético) | **1,7** |
| Bends / vibrato | não existiam | **3/3 bends e 7/7 vibratos**, 0 falsos; efeitos nativos na TAB |
| Voz no Estúdio HD | MuScriptor medium (não ouviu voz no Kiss, no Spring e no a cappella) | **PESTO no stem de voz**: canto sintético com fim 0,375 → **0,815** |
| Chimbal | limiar 0,11 / 50 ms | inalterado (0,36 cortaria 15–66 golpes reais) |
| Bumbo/caixa, trava de oitava do BPM, velocity RMS | — | intactos |
| Cifra | `\| F \| F \| G \|` estático | acordes sobre a letra do Setlist, acorde atual destacado, rolagem automática, harmonia pelo baixo |
| SoundFonts | FluidR3, GeneralUser | + **MuseScore General** e **FatBoy** |
| HUD | por cima do cabeçalho | faixa própria + arrastável |
| Transkun V2 / Whisper | — | adiados para a v6.5 (sem piano / sem gabarito de letra) |

#### 11. Como os motores trabalham juntos (Estúdio HD, sem passadas desperdiçadas)
1. **`.beatmap` v5** (C++, já salvo com o VS) dá a grade; o **Beat This!** só refina se estiver na mesma oitava (trava ±15% da v6.3) e ganhar no erro dos ataques.
2. **HTDemucs 6s** roda **uma vez** e entrega bateria, baixo, voz, guitarra, piano e outros (stems abaixo de 12% do mais forte são ignorados).
3. **MuScriptor** (medium): 1 passada no VS (baixo e o que mais estiver no MuScriptor) + 1 passada **só no stem de guitarra**, com Skip Silence (−45 dB no VS, −52 dB no stem) e Cancelar a cada 16 tokens.
4. **PESTO** (8,8 MB) roda no stem de **voz** (melodia da Voz) e no stem de **guitarra** (bends/vibrato) — o mesmo modelo, sem pacote extra.
5. **ADTOF** no stem de bateria 44,1 kHz (golpes + velocity pelo pico RMS).
6. **HPSS + Basic Pitch** só onde é melhor ou necessário: teclado (venceu o MuScriptor no Spring), acordes (guitarra + piano + baixo) e pistas que o MuScriptor devolve vazias.
7. **Cifra**: acordes por batida (Viterbi em C++) → estabilizados por meio-compasso e pelo baixo transcrito → linha do tempo salva com a cifra.
8. **Transkun V2** (piano) e **Whisper** (letra) ficam fora até haver áudio/gabarito para provar ganho.

- [x] **v6.5 — Auditoria de ponta a ponta contra os gabaritos `.mid` (06/12/2026):**

#### 1. Auditoria `v6.3 → v6.4` (o que mudou no motor)
`git diff 6c79ed5..40dab53`: na transcrição, só três coisas mudaram — (a) **2ª passada do MuScriptor no stem de guitarra** (Estúdio HD), (b) **Voz do Estúdio HD pré-selecionada no PESTO**, (c) bends/vibrato pelo PESTO (só marcações, não mexem em notas) + harmonia da cifra (só a cifra). HTDemucs, Beat This!/trava de oitava, ADTOF, quantização (`TxScoreBuilder`, grade única do `.beatmap` para todas as pistas) e a geração do alphaTab ficaram iguais.

**Causa raiz (medida):** a 2ª passada da guitarra. No gabarito do Kiss a guitarra caiu de **F1 0,852 → 0,307** e o **ritmo de 0,951 → 0,493** — a guitarra deixava de cair nos mesmos tempos das outras pistas ("cada instrumento num tempo diferente"). As cenas sintéticas da v6.4 (onde a passada no stem ganhava) não representavam uma banda real. A voz no PESTO tirava a voz do MuScriptor nos casos em que ele ouve voz. O baixo não teve mudança de código entre as versões (0,891 no Kiss nas três); a perda percebida vinha da guitarra fora do tempo.

#### 2. Material e método
- Gabaritos novos: `Kiss_-_Creatures_Of_The_Night_Visualizer_mixed_2.mid` (121,43 BPM fixo; bateria 1.846, guitarra 1.588, baixo 1.132 notas; voz só 8 notas → **voz do Kiss sem gabarito útil**) e `Sonic1_SpringYardZone.mid` (100 BPM; baixo, sax = melodia, polysynth/brass/crystal = teclado, bateria). O `.gp5` do Spring não foi usado (o `.mid` tem as mesmas partes).
- Músicas **inteiras** (Kiss 244 s, Spring 128 s), mesma cadeia do app: HTDemucs 6s → `.beatmap` v5 (`run_real`) → ADTOF / MuScriptor medium / PESTO. Deslocamento do gabarito achado pelos golpes de bumbo/caixa do ADTOF (Kiss −1,93 s, 739 casados; Spring −0,52 s, 559 casados).
- **F1 nota** = posição na grade do `.beatmap` a ±⅛ de semínima + altura (bateria: peça); **ritmo** = só posições. Scripts em `tools/transcribe-lab/v65/`.

#### 3. Tabela v6.3 × v6.4 × v6.5 (Estúdio HD, F1 nota / ritmo)
| Pista | Kiss v6.3 | Kiss v6.4 | **Kiss v6.5** | Spring v6.3 | Spring v6.4 | **Spring v6.5** |
|---|---|---|---|---|---|---|
| Bateria (ADTOF) | 0,856 | 0,856 | **0,856** | 0,705 | 0,705 | **0,705** |
| · bumbo / caixa / chimbal | 0,813 / 0,933 / 0,898 | igual | igual | 0,863 / 0,843 / 0,639 | igual | igual |
| Baixo (MuScriptor no VS) | 0,891 / 0,922 | 0,891 / 0,922 | **0,891 / 0,922** | 0,818 / 0,849 | igual | **0,818 / 0,849** |
| Guitarra | 0,852 / 0,951 (VS) | **0,307 / 0,493** (stem) | **0,852 / 0,951** (VS) | sem guitarra: ~234 falsas (VS + portão) | 229 falsas | ~234 falsas |
| Voz / melodia | MuScriptor: 0 notas → PESTO | PESTO | MuScriptor → PESTO | MuScriptor: 0 → PESTO 0,321 / 0,538 | 0,321 / 0,538 | **0,321 / 0,538** |
| Atraso médio × gabarito | bateria 0 ms (referência), MuScriptor 16–19 ms | — | — | MuScriptor 30 ms, PESTO 25 ms | — | — |

Os atrasos entre motores (≤ 30 ms) ficam bem abaixo de ⅛ de semínima (62 ms a 121 BPM) — não são eles que desalinham a partitura; a grade mestre já é única (todas as pistas passam pela mesma `quarterAt` do `.beatmap`/Beat This!). Por isso não entrou nenhuma compensação por motor. Para referência: o MuScriptor medium faz a bateria do Kiss em 0,908 (ADTOF 0,856) e a do Spring em 0,734 (ADTOF 0,705), mas o ADTOF fica como está por ordem expressa (bumbo/caixa sem duplo disparo).

#### 4. Aprovado (com os números)
- **Guitarra de volta ao VS completo** (remove a 2ª passada da v6.4): Kiss 0,307 → **0,852**; e 1,6× menos tempo (a passada no stem gastava 1.838 s no Kiss contra 1.118 s do VS inteiro na bancada).
- **Voz de volta ao MuScriptor** em Equilibrado e Estúdio HD (como na v6.3), com o PESTO só quando o MuScriptor não ouve voz. O PESTO segue **apenas como camada auxiliar** de bends/vibrato sobre as notas já cravadas da guitarra (não cria nem move notas).
- **Violão solo (The Last of Us):** o HTDemucs manda o polegar do violão para o stem de **baixo** (baixo/VS = 0,31 no violão sozinho); só no stem de guitarra o MuScriptor perdia 4 de 12 graves (8/12). Com a guitarra no VS, os graves ficam; e a volta ao Basic Pitch quando o MuScriptor não acha uma pista agora vale **só para o Teclado** — antes o "baixo" do Basic Pitch transcrevia esse vazamento do polegar como ruído.
- **Transkun V2 (opcional, Teclado, só Estúdio HD):** front-end em C++ (conferido com o fixture `ref3b`, |Δ| máx 1e-5) e Viterbi semi-CRF em Kotlin (fixtures `ref3c` real, sintético e com início forçado: idênticos). Pacote único `transkun_v2.pack` (55,4 MB, SHA-256 `3af94cd0…`) no Release `models-v6`, publicado por `studio-models-v6.yml`.

| Piano | Transkun V2 | HPSS + Basic Pitch (atual) |
|---|---|---|
| Piano com gabarito (baixo + sax + polysynth do Spring num piano GM, 60 s, 510 notas) — F1 / precisão / revocação | **0,913** / 0,976 / 0,859 | 0,540 / 0,644 / 0,465 |
| Solo de piano real (Fairy Tail, 149 s): notas · tempo na bancada x86 2 núcleos | 423 · 151,6 s (~1× tempo real) | 436 · 7,8 s |
| Concordância entre os dois no piano real | 0,636 | — |
| Pico de RAM | ~2,1 GB por segmento de 16 s (segmento de 8 s: 874 MB, mas F1 cai para 0,503) | < 100 MB |

Por isso: opção na pista de Teclado, **fora do pré-ajuste** (sintetizador/órgão seguem no Basic Pitch) e liberada só no perfil **Estúdio HD**.
- **Transcrição em segundo plano:** `TranscriptionJobs` (escopo do processo) + `TranscriptionService` (`foregroundServiceType="dataSync"`, permissão `FOREGROUND_SERVICE_DATA_SYNC`, `onTimeout` do Android 15 tratado, *wake lock* parcial). Notificação com "% · bloco X de Y" e botão **Cancelar**; sair da tela ou trocar de aba não cancela mais, e o resultado é salvo pelo próprio trabalho.
- **Cifra:** em retrato (< 520 dp) os controles vão em duas linhas (Tom/Letra; Seguir/Apagar). As linhas agora são presas aos **compassos do `.beatmap`**: cada linha de letra começa no meio-compasso mais próximo, a coluna de cada acorde é a posição dele em compassos (não mais a proporção de caracteres), o número do compasso aparece à esquerda e o destaque segue o tempo real de cada acorde.

#### 5. Descartado (com os números)
| Proposta | Medido | Decisão |
|---|---|---|
| Chimbal abaixo de 0,11 (0,07–0,085) | Kiss: chimbal 0,898 → 0,887 (0,085) → 0,886 (0,07), 837 → 876 golpes para 820 no gabarito (fantasmas); Spring: 0,639 → 0,666 → 0,681 (515 → 581 de 1.053) | **Rejeitado**: ganha no Spring mas gera chimbais fantasmas no Kiss; bumbo/caixa intactos em qualquer caso |
| Guitarra Base × Guitarra Solo no MIDI | Gabarito do Kiss: 121 compassos com guitarra, **0** compassos "solo" (monofônicos e agudos); polifonia típica 3 notas (59 compassos) — base e solo se misturam no mesmo compasso | **Descartado**: não há como medir nem separar sem confundir a TAB; fica uma pista de guitarra |
| Compensação de atraso por motor ("relógio mestre") | atrasos de 16–30 ms entre motores, < ⅛ de semínima | Desnecessária: a grade já é única |
| Guitarra no stem (v6.4) | Kiss 0,852 → 0,307 | **Removida** |
| Voz pelo PESTO no Estúdio HD (v6.4) | sem ganho no gabarito; tirava a voz do MuScriptor quando ele ouve | **Revertida** |

- [x] **v6.6 — Sincronia e notas do arquivo final (06/12/2026):**

#### 1. Método: o arquivo que o alphaTab recebe, não a saída do modelo
A v6.5 media a saída crua dos modelos. Nesta rodada a cadeia inteira foi reproduzida linha a linha — `TxGrid` → `TxScoreBuilder` → `StudioMidiImport.toScore` (12 unidades por semínima, tercinas, segmentos, legato) → `StudioFretResolver` → sync points (`ScoreSync`) → eventos do synth (`StudioMidi`) — com as notas reais do MuScriptor medium, do ADTOF e do PESTO e o `.beatmap` do C++ real (`run_real`: Kiss 121,42 BPM, Spring 99,99 BPM, ambos confiáveis). Depois a mesma conta virou teste JVM com o código Kotlin de verdade (`TranscriptionChainTest`, fixtures em `app/src/test/resources/transcription/`), que mede ataques e durações **dos eventos do synth no tempo do VS** contra os gabaritos `.mid`. O teste do CI deu exatamente os números da bancada.

`git diff v6.2..v6.5`: grade, quantização, sincronia e synth (`TxGrid`, `TxScoreBuilder`, `toScore`, `ScoreSync`, `StageScoreScreen`, `StudioMidi`, `AudioEngine`) são idênticos nas três versões. Os quatro erros abaixo já existiam na v6.2.

#### 2. Erros corrigidos
| Erro | Onde | Causa | Correção |
|---|---|---|---|
| **E1** — partitura fora do tempo com `.beatmap` não confiável ou ausente | `StudioTranscriber.run` (`gridJson` só na grade neural), `StageScoreScreen` (só usa o mapa se `isTrusted`), `ScoreSync.applySyncPoints` (sem grade: 1 ponto, ignorava o `barOffset`) | as notas eram quantizadas no `.beatmap` (ou na grade fixa) e tocadas com um único sync point no BPM inteiro: 1 compasso de atraso (as duas músicas começam com `firstBar −1`) + deriva (Kiss: −0,74 s no fim) | toda transcrição grava em `grid.json` a grade usada (`TxGrid.json`: `.beatmap`, neural ou fixa — a fixa agora é montada pelo mesmo leitor do cursor); sem grade, o ponto único respeita o `barOffset` |
| **E2** — notas graves apagadas ou uma oitava acima | `StudioImport.toScore` (afinação padrão fixa) + `StudioFretResolver.candidatesFor` | o filtro de extensão aceita guitarra até Dó2 e baixo até Si0, mas a TAB era sempre Mi padrão / baixo de 4 cordas: acorde com nota abaixo da 6ª corda virava só a nota aguda; nota solta subia 1 oitava | afinação pela nota mais grave da pista (`StudioTabTuning`: padrão → Drop D → Drop C; baixo 4 → 5 cordas, presets do alphaTab) e acorde com nota fora do braço mantém as outras notas (a inalcançável vai para a oitava tocável) |
| **E3** — notas esticadas e pausas engolidas | `TxScoreBuilder.build` (`legatoSlots = 4`) | pausa de até 1 semínima virava duração da nota anterior: a melodia dobrava de duração (mediana 0,40 → 0,75 semínima) | `LEGATO_SLOTS = 1` (1 semicolcheia); a bateria segue com 1 tempo |
| **E4** — fim da grade neural | `ScoreSync.BeatGrid.fromBeatMapJson` sem `barNumbers` | as 1–3 batidas finais valiam 2–4 semínimas cada | o último grupo também é tratado como compasso incompleto |

#### 3. Tabela v6.2 × v6.3 × v6.5 × v6.6 (arquivo final, F1 nota ±⅛ de semínima; "dur" = duração certa a ±1/16)
| Medida (eventos do synth × gabarito) | v6.2 | v6.3 | v6.5 | **v6.6** |
|---|---|---|---|---|
| Kiss guitarra — F1 · notas entregues (de 1.718) | 0,857 · 1.653 | 0,857 · 1.653 | 0,857 · 1.653 | **0,868 · 1.718** |
| Kiss guitarra — dur | 0,921 | 0,921 | 0,921 | **0,934** |
| Kiss baixo — F1 · dur | 0,914 · 0,930 | igual | igual | **0,913 · 0,950** |
| Spring baixo — F1 · dur | 0,725 · 0,811 | igual | igual | **0,793 · 0,863** |
| Spring melodia (PESTO no stem Outros) — F1 · dur | 0,292 · 0,725 | igual | igual | 0,292 · **0,922** |
| `.beatmap` **não confiável** — Kiss baixo / Spring baixo | 0,336 / 0,046 | igual | igual | **0,913 / 0,793** (igual ao confiável) |
| Sem `.beatmap` (grade fixa) — notas entregues × transcritas | ~1 compasso fora quando há anacruse | igual | igual | **0,989** |

O MuScriptor e o ADTOF dão a mesma saída nas três versões nestas músicas (a v6.2 ainda não tinha o filtro de extensão — no Spring isso eram 198 notas de "guitarra" a mais, todas falsas, antes do portão do teclado). A bateria não muda (0,856 Kiss / 0,705 Spring).

#### 4. Descartado (com os números)
| Proposta | Medido | Decisão |
|---|---|---|
| Basic Pitch de volta só nos trechos em que o MuScriptor deixou guitarra/baixo mudos (≥ 2, 4 ou 8 s), com HPSS + portões do app | Kiss guitarra +6 notas, **0 certas** (0,852 → 0,850); Kiss baixo +1, 0 certas; Spring baixo: nenhum trecho mudo ≥ 4 s (as notas que faltam estão no meio das frases); Spring "guitarra" (não existe): +1 a +5 falsas | **Rejeitado** |
| Tercinas decididas por pista (não só pela bateria) | Spring baixo 0,793 → 0,789; Kiss guitarra 0,868 → 0,861 | **Rejeitado** |
| Sem tercinas | Spring baixo 0,725 → 0,602 | **Rejeitado** (a bateria segue decidindo) |
| Legato 0 (sem absorver nenhuma pausa) | igual ao legato 1 nas durações (±0,004), TAB mais picotada | legato 1 |
| Grade neural / trava de oitava como causa | Beat This! não foi escolhido em nenhuma das duas (Kiss: erro 0,117 × 0,104 do `.beatmap`; Spring: instável) | sem mudança |
| Skip Silence, emenda dos blocos, cache fp16 do decodificador Kotlin, bends | nenhum bloco pulado (mínimo −28/−36 dB); emenda confere com a referência; tokens divergem um pouco com a mesma qualidade (guitarra 0,791 × 0,804); 5 bends no Kiss inteiro, sem mexer em ataque/duração | sem mudança |
| MuScriptor large no S25 | o aparelho informa ~10,9 GB e o large pede 12 GB; continua só por escolha manual (sem medição nova) | sem mudança |

**Atenção ao usar:** a partitura transcrita passa a seguir a grade gravada na transcrição. Se o `.beatmap` do VS for corrigido depois (Tempo 1, BPM), transcreva de novo — ou use o deslocamento de compasso/ajuste fino do Estúdio.

- [x] **v6.7 — Notas e figuras rítmicas da partitura (06/12/2026):**

#### 1. Auditoria v6.1 → v6.6 (só notas e figuras)
- A release `V6.1` (APK de 04/12) ainda não tinha o Estúdio; o código "v6.1" (`d34a609`, Basic Pitch por stem, legato 2) nunca virou APK. Legato: 2 (v6.1) → 4 (v6.2–v6.5) → 1 (v6.6).
- Figura certa (altura + ataque + duração exatos, contra o tempo do próprio `.mid`): Kiss guitarra 0,230 (v6.1) · 0,795 (v6.2/6.3/6.5) · **0,268 (v6.4, guitarra no stem)** · 0,831 (v6.6); Kiss baixo 0,117 · 0,841 · 0,841 · 0,862; Spring baixo 0,119 · 0,129 · 0,129 · 0,163. Nas notas casadas o ataque escrito é exato em 99–100% em todas as versões.
- O decodificador Kotlin no caminho real do app (VS → 22,05 kHz → 16 kHz, mel C++, cache KV folgado), música inteira, contra a referência Python: Kiss guitarra 0,841 × 0,852, baixo 0,887 × 0,891, bateria 0,910 × 0,908; Spring baixo 0,812 × 0,818, bateria 0,728 × 0,734 — diferença ≤ 1,1 ponto, não é a causa.

#### 2. Viabilidade e decisão
| Falha | Opções medidas | Decisão |
|---|---|---|
| **F1** — bends/vibrato do PESTO | Atual: Kiss 5 bends, **5 falsos** (gabarito sem pitch bend; as 5 notas estão certas e tocavam até 1½ tom acima). Dobra por módulo 1.200 cents + rejeição do 3º e 5º harmônicos: **ainda 1 falso** no Kiss. No caminho do app (notas do MuScriptor no VS) a cena sintética com gabarito dá **0 de 3 bends e 0 de 7 vibratos** nas duas versões; violão, A Vila, guitarra do anexo, Spring: 0 bends em ambas | **Desligado**: guitarra 100% limpa. `StudioGuitarExpression.kt`, a passada do PESTO no stem de guitarra e `applyExpression` saem do app (menos uma passada de rede no Estúdio HD) |
| **F2** — fase do compasso | `BarPhase` (Kotlin): bumbo/caixa do ADTOF por posição no compasso. Só desloca em 4/4 ou 2/4 com caixa ≥ 3× mais em 1/3 que em 2/4 (≥ 16 golpes, nos dois tempos), bumbo ≥ 1,5× mais em 2/4 e desempate com folga (bumbo + 2 × prato). Kiss inteiro → **+1** (caixa 115/109 nos tempos 1/3; prato 38 no novo tempo 1); recorte do Kiss → +1; Spring, recorte do Spring, A Vila (caixa só no 3 = meio-tempo), cenas sintéticas → **0**; Spring com o Tempo 1 errado de propósito (±1) → volta ao certo; 3/4 e 6/8 → nunca mexe; sintético com o Tempo 1 errado e bumbo igual no 1 e no 3 → 0 (sem desempate não arrisca) | **Entrou**. Muda só a grade da transcrição (`grid.json`); o `.beatmap` do Palco fica como está |
| **F3** — legato da guitarra/baixo | v6.6 (1 semicolcheia sempre) × sem legato só nos tempos de tercina/sextina × legato = 1 passo da tercina | **Sem legato nos tempos de tercina** (os outros dois não ganham nada) |
| **F4** — legato da voz/melodia | 1 (v6.6): 41 pausas escritas, **25 falsas**, duração ±1/16 0,922 · 2: 20 pausas, **5 falsas** (6 na bancada Python), 0,804 · 4: 14 pausas, 1 falsa, 0,725 | **2 (1 colcheia)** — veja a troca abaixo |
| Legato 0 em todas as pistas | Kiss baixo: pausas falsas 3 → 19 | Descartado |

#### 3. Antes (v6.6) × depois (v6.7), arquivo escrito × gabaritos
| Música / pista | Medida | v6.6 | v6.7 | |
|---|---|---|---|---|
| Kiss — guitarra | notas no tempo certo do compasso | 0% (todas um tempo deslocadas) | **100%** | ganho |
| | notas ligadas atravessando a barra | 29 | **0** | ganho |
| | bends falsos (Estúdio HD) | 5 | **0** | ganho |
| | figura certa · duração exata · notas | 0,831 · 0,911 · 1.718 | 0,831 · 0,911 · 1.718 | igual |
| Kiss — baixo | tempo certo do compasso · ligaduras na barra | 0% · 10 | **100% · 0** | ganho |
| | figura certa · pausas do gabarito mantidas · pausas falsas | 0,862 · 0,837 · 3 | igual | igual |
| Spring — baixo | figura certa | 0,163 | **0,208** | ganho |
| | duração exata · ±1/16 | 0,224 · 0,863 | **0,285 · 0,866** | ganho |
| | pausas falsas · compasso | 5 · 100% | 5 · 100% | igual |
| Spring — melodia (PESTO) | pausas escritas · falsas | 41 · 25 | **20 · 5** | ganho |
| | duração ±1/16 · exata · figura certa | 0,922 · 0,392 · 0,073 | 0,804 · 0,275 · 0,051 | **perda (troca)** |
| The Last of Us — violão | notas · pausas · ligaduras · bends | 183 · 0 · 0 · 0 | igual | sem mudança (sem bateria, sem tercinas) |
| Fairy Tail — piano | Teclado | — | igual por construção (regra de legato do Teclado = v6.6, sem bateria, sem guitarra) | sem mudança |

**A troca da melodia:** o PESTO corta a nota quando a confiança cai; com legato de 1 semicolcheia, 25 das 41 pausas escritas na melodia do Spring não existem no gabarito (leitura picotada). Com 1 colcheia ficam 5, e a duração ±1/16 volta a 0,804 — ainda acima da v6.5 (0,725), que é o que daria o legato 4 pedido (1 falsa, mas 0,725 e figura certa 0,036). Ficou a 1 colcheia por equilibrar as duas medidas; a voz do Kiss não tem gabarito útil (8 notas). O `.gp5` do Kiss não chegou nesta conversa (só o do Spring, com as mesmas partes do `.mid`).

Teste no CI: `TranscriptionChainTest` (cadeia real Kotlin → eventos do synth) trava F1 (nenhum bend/vibrato na partitura), F2 (deslocamento +1 no Kiss, 0 no Spring, volta do Spring errado de propósito, 3/4, 6/8, meio-tempo e empate não mexem; 1ª nota da guitarra do Kiss abre compasso; ≤ 3 ligaduras na barra), F3 (duração exata do baixo do Spring ≥ 0,27) e F4 (≤ 24 pausas na melodia, ≤ 8 falsas). Scripts: `tools/transcribe-lab/v67/`.

- [x] **v6.8 — Memória e velocidade do MuScriptor (06/12/2026):**

#### 1. Diagnóstico unificado (`novo2.mid`, S25, MuScriptor medium, 641 s com 4 threads)
- **O `novo2.mid` é o MuScriptor funcionando:** concorda 96% com a réplica da bancada v6.7 do mesmo VS (o MP3 da bancada é byte a byte o mesmo do S25). Contra o gabarito: guitarra 1.442 de 1.588 notas certas (figura certa 0,831), baixo 1.067 de 1.132 (figura 0,870). As notas ficam exatamente **1 compasso (4,000 semínimas)** depois do gabarito, em todas as pistas e sem deriva (a medida anterior de 3,917 semínimas / 41 ms era empate da busca).
- **O `.mid` ruim anterior era o Basic Pitch:** concorda 96% (guitarra) e 93% (baixo) com o Basic Pitch da bancada. Causa: com o **large** escolhido, `StudioMuScriptor.allocCache` pediu `ByteBuffer.allocateDirect` de 261.881.856 bytes (cache de 888 posições × 294.912 bytes/token) + 19 de cabeçalho = **261.881.875**, exatamente o OOM do relatório — no Android o `allocateDirect` mora no heap gerenciado (teto 512 MB com `largeHeap`, já ligado). Antes disso o prefixo já tinha copiado o `kv_new` (167 MB no large) duas vezes para o heap (`getShortBuffer` + `ShortBuffer.allocate`). O `runCatching` do Transcritor caiu no Basic Pitch com uma linha discreta no relatório.
- **Erros que sobram na guitarra são do modelo** (c. 34 corrida 1/16 adiantada; c. 51–52 acordes sustentados re-atacados com Eb2 a mais; c. 88–89 quintas 50/55 a mais e 79 no lugar de 77). Fundir re-ataques foi medido e piora (figura 0,831 → 0,385): **sem pós-filtro**.
- **Voz:** o MuScriptor não ouviu voz (0 notas) e o PESTO escreveu 233; a classe de altura bate 37% com a melodia do karaokê (acaso 8%), só 20 notas exatas. Sem gabarito de voz: **sem mudança na voz**.
- **Seletor:** na captura, o "Em uso ✓" era do medium — a linha de botões de cada variante vinha embaixo do nome e parecia pertencer à variante seguinte.

#### 2. O que entrou
| Item | Mudança | Medido / garantido |
|---|---|---|
| Cache KV nativo | `MuKvCache` (Kotlin) + `MuKvCache.h`/JNI: calloc zerado + `NewDirectByteBuffer`; crescimento 1,5× copiando só as posições preenchidas; `kv_new` escrito pelo ORT direto num buffer nativo (saída "pinada") e copiado pelo C++; `releaseCache` no `finally` de cada bloco, `close` idempotente (Cancelar incluso). Folga +384 mantida | Heap Java do KV: **0** (v6.7 no large: 262 MB de cache + 2 × 167 MB do prefixo). Bancada (Kiss, 3 blocos): tokens **idênticos** à v6.7 no small e no medium; nativo vivo = 0 depois de cada bloco; pico nativo 62,5 MB (small) / 95,4 MB (medium). Tempo: small 9,6–10,4 s × 10,3–11,2 s; medium igual (±5%). ASan/LSan no C++ (200 ciclos) sem erro nem vazamento |
| Buffers do HTDemucs | entradas/saídas (~96 MB no 6 stems) em memória nativa, devolvidas no `finally`; contador de sessões ONNX abertas conferido antes do MuScriptor | nada do separador fica no heap esperando o GC quando o MuScriptor abre |
| Cadeia de queda | escolhida → medium → small → Basic Pitch (`MuBudget`). Cada degrau só abre com `MemoryInfo.availMem` ≥ pesos + pico do cache (teto do bloco com o cache anterior vivo no último crescimento) + 1,2 GB; falha (OOM, modelo ilegível) desce um degrau; Cancelar não desce | RAM livre exigida: small 1,44 GB · medium 1,85 GB · large 3,60 GB. Aviso no topo do relatório: **âmbar** ao descer de variante, **vermelho fixo** no Basic Pitch |
| Threads | sem os tetos fixos (4 do MuScriptor, 6 do `StudioOnnx`); Estúdio HD: blocos 1–3 com fala medem 4, 6 e 8 threads (até os núcleos; bloco com < 32 tokens não conta; fecha em 6 blocos), o resto usa a menor ms/token; `allow_spinning` só no decodificador; bateria ≥ 42 °C ou app fora do primeiro plano → 4 threads sem spin até o fim. Equilibrado/Leve seguem 4/2; os demais modelos no Estúdio HD continuam em 6 | bancada de 2 núcleos (medium): 1 → 2 threads 1,57×; spin desligado 10% mais lento. Estimativa no S25 (8 núcleos): 641 s → ~370–480 s — **a confirmar no aparelho** (o relatório mostra os ms/token medidos) |
| SoundFont do usuário | `.sf2` personalizada lida pelo C++ pelo caminho; a importação copia em blocos de 64 KB para o arquivo e só confere o cabeçalho | antes: o arquivo inteiro (até 256 MB) no heap Java ao abrir e ao importar |
| Seletor do MuScriptor | um cartão por variante: nome, parâmetros, tamanho, estado ("Em uso", "Baixada", "Não baixada") e botões dentro do cartão; "Em uso" só para a escolhida **e** baixada | sem ambiguidade de linha |

#### 3. Positivos e negativos
- **Positivos:** o large deixa de ser barrado pelo heap Java; uma queda nunca mais é silenciosa; o caminho do medium (o que o S25 usa hoje) dá os mesmos tokens com menos cópias.
- **Negativos / riscos:** a calibração reabre o decodificador até 3 vezes (no large, alguns segundos por reabertura); a estimativa de RAM é conservadora (pior caso do bloco) e pode fazer o large descer para o medium num aparelho com pouca RAM livre — o aviso âmbar mostra quando isso acontece; o ganho de threads/spin no S25 **ainda não foi medido** no aparelho.
- **Large continua experimental** até uma transcrição completa no S25 com o relatório da v6.8.

#### 4. Descartes respeitados
`largeHeap` não mexido (já `true`); folga de +384 do cache mantida; modelo não re-exportado com o cache dentro do grafo; sem pós-filtros para os erros do modelo na guitarra (fundir re-ataques: 0,831 → 0,385); voz sem mudança enquanto não houver gabarito de voz.

Teste no CI: `MuMemoryTest` — cache KV (300 blocos com crescimento, conteúdo e zeros conferidos, alocações = liberações, pico constante; cancelamento e falta de memória no meio do bloco sem vazamento), orçamento por variante (o cache de 888 posições do large = o OOM do S25), ordem e simulação da queda (âmbar/vermelho, Cancelar sobe), calibração de threads e regra térmica, estado dos cartões. Script da bancada: `tools/transcribe-lab/v68/`.

- [x] **v7.0 — Marco final (07/12/2026):**

#### 1. Comparação oficial: Basic Pitch × MuScriptor medium × MuScriptor large (S25, VS de "Creatures of the Night")
Arquivos do S25: `.mid` antigo (queda no Basic Pitch), `novo2.mid` (medium, V6.7) e o `.mid` do large (V6.8). Gabarito: `kiss-creatures_of_the_night.gp3` (guitarra 1.588 notas, baixo 1.132); voz contra a melodia do `Creatures Of The Night 1 (Karaoke).mid` (canal 6, 191 notas). Nota certa = mesma altura com ataque a ±⅛ de semínima; figura = ataque a ±0,1 e duração a ±0,04 semínima. Os três arquivos ficam 1 compasso depois do gabarito, sem deriva. Script: `tools/transcribe-lab/v70/v70cmp.py`.

| | Basic Pitch | MuScriptor medium | MuScriptor large |
|---|---|---|---|
| Guitarra — notas certas | 602 (37,9%) | **1.442 (90,8%)** | 1.271 (80,0%) |
| Guitarra — figura certa | 0,224 | **0,831** | 0,727 |
| Guitarra — sobras (re-ataques) | 892 (568) | 269 (145) | **251 (118)** |
| Guitarra — oitava trocada | 152 | **33** | 112 |
| Baixo — notas certas | 381 (33,7%) | **1.067 (94,3%)** | 947 (83,7%) |
| Baixo — figura certa | 0,124 | **0,870** | 0,736 |
| Baixo — sobras (re-ataques) | 444 (215) | **145 (107)** | 159 (112) |
| Solo c. 34 (16 notas) — certas | 0 | 0 | 0 |
| Acordes sustentados c. 51–52 (13) — certas / re-ataques | 2 / 32 | **8** / 18 | 5 / **6** |
| Riff de Sol2 c. 88–89 (55) — certas / figura | 10 / 9 | **47 / 35** | 29 / 27 |
| Voz (191) — altura exata | 0 notas | 18 (PESTO, 233 notas) | **57 (MuScriptor, 184 notas)** |
| Tempo do MuScriptor no S25 | — | **641 s** (4 threads) | 2.376 s (4 threads sem spin) |

- **Large × medium:** 1.334 notas de guitarra em comum (88% do large). O large perde em notas espalhadas pela música toda (22 compassos com ≥ 4 notas a menos, não um bloco cortado) e troca mais oitavas; ganha na voz e tem menos re-ataques nos acordes sustentados (c. 51–52).
- **Solo c. 34:** nenhum dos três acerta (a corrida sai uma semicolcheia adiantada nas duas variantes do MuScriptor). Erro do modelo: fica para o re-scan de solo (abaixo).
- **Decisão:** o **medium segue como padrão recomendado do Estúdio HD**. O large fica **Ultra / Experimental**, só para uso offline, sem pressa; o cartão do seletor mostra esses números. O tempo do large foi medido com o governador da V6.8 travado em 4 threads desde o bloco 1 (corrigido abaixo), então o 3,7× é o pior caso.

#### 2. Governador térmico dinâmico (corrige a trava da V6.8)
Na V6.8, bateria ≥ 42 °C ou app em segundo plano no bloco 1 travava a música inteira em 4 threads sem spin. Agora a decisão é tomada **antes de cada bloco**, com histerese (`MuThreads.Governor`):

| Faixa | Condição (bateria do S25: 30–32 °C em repouso, 41–44 °C sob carga) | Decodificador |
|---|---|---|
| FULL | < 43,5 °C, primeiro plano | melhor contagem calibrada (até 8) + `allow_spinning = 1` |
| WARM | 43,5–45,9 °C, primeiro plano | 6 threads, sem spin |
| HOT | ≥ 46,0 °C ou segundo plano | 4 threads, sem spin |

Desce na hora; sobe sozinho — de HOT para WARM abaixo de 45,5 °C em primeiro plano, para FULL abaixo de 42,5 °C. A calibração 4/6/8 pausa fora da faixa FULL e continua quando ela volta. O decodificador só é reaberto quando threads/spin mudam. O relatório mostra os blocos por configuração, as trocas de faixa e a temperatura máxima da bateria. Teste: `MuMemoryTest.thermalGovernorPerBlockWithHysteresis`.

#### 3. Etapa 7.5 — auditoria e correções
| # | Área | Encontrado | Correção |
|---|---|---|---|
| 1 | MuScriptor | governador térmico travava em 4 threads até o fim | governador bloco a bloco com histerese (acima) |
| 2 | Vídeo (mux WAV → AAC + MP4) | qualquer exceção no meio deixava `MediaCodec`, `MediaExtractor`, `MediaMuxer` e o WAV abertos (codec de hardware preso até o processo morrer); quadros de vídeo > 1 MB (chave em 4K) estouravam o buffer fixo e derrubavam o mux | liberação no `finally`; buffer do tamanho `KEY_MAX_INPUT_SIZE` (mín. 4 MB) |
| 3 | Vídeo (thread de áudio) | erro no meio da gravação deixava o WAV separado aberto e com cabeçalho de tamanho 0 | `finally` fecha o arquivo e grava o cabeçalho com os bytes já escritos |
| 4 | Backup .ZIP | a SoundFont `.sf2` importada pelo usuário não entrava no backup (não dá para baixar de novo) | entra como `studio_soundfont/custom.sf2`; restauração confere o cabeçalho RIFF/sfbk e o limite de 256 MB |
| 5 | Backup .ZIP | segunda implementação de backup (`StageStudioExtensions`) sem os projetos do Estúdio, sem nenhuma chamada | removida; o backup do Perfil é o único |
| 6 | C++ | com `-Wall -Wextra`: campo `mVsPulledLastBlock` sem uso no `StudioSynth` | removido; `-Wall -Wextra -Werror` ligados nas fontes do app |
| 7 | Kotlin | 0 avisos | `allWarningsAsErrors` ligado: aviso novo quebra o build |
| 8 | APK (7.5.2) | Minify/R8 desligado | R8 + `shrinkResources` no `assembleRelease` com `proguard-rules.pro` (JNI do app, `ai.onnxruntime.**`, `net.alphatab.**`, enums); o CI confere que as classes JNI/ONNX continuam com o mesmo nome no dex. Release R8: **33,8 MB** × debug 93,4 MB |

**Conferido sem precisar de mudança:** pares `Get*/Release*` do JNI equilibrados; restauração do .ZIP protegida contra *zip-slip* (só o nome do arquivo é usado; o Estúdio confere `studio/<id>/<arquivo>`); rotação sem perda de estado (`configChanges` na Activity); HUD amostra só com o app visível (`repeatOnLifecycle(STARTED)`); Cancelar a transcrição devolve a memória nativa (cache KV, buffers do HTDemucs) e não reaproveita stems pela metade (o carimbo só é gravado no fim); `MuMemoryTest` cobre 300 blocos sem vazamento.

**Limites desta auditoria:** a varredura foi no código e no build (CI). Estresse de áudio Oboe (troca rápida Palco ↔ Estúdio, L/R, efeitos, gravação), reprodução mista e alphaTab não podem rodar sem o aparelho e ficam para o checklist no S25. O APK publicado continua sendo o **debug** (assinado pelo CI, mesmo nome que o atualizador do app baixa); o release R8 sai sem assinatura enquanto o CI não tiver chave, por isso ainda não foi instalado nem testado no aparelho.

#### 4. Descartes mantidos
`largeHeap` intacto; folga de +384 do cache mantida; modelo não re-exportado; sem PESTO na guitarra; sem pós-filtro de fusão de re-ataques; voz sem mudança enquanto não houver gabarito vocal (a melodia do karaokê serve só de referência).

### Backlog v7.1+ (registrado, fora da v7.0 — agora planejado na Frente 6 da FASE v7.1)

#### "Recalibrar BPM / Tempo 1 com stems"
Viável e útil nas músicas difíceis, mas **não entrou na 7.4** para não mexer no motor de importação: exige (1) uma função JNI nova que rode o `SmartBeatFlywheel::analyzeVsPcm` sobre o stem de bateria (ou bateria+baixo) sem trocar a faixa carregada no motor, (2) serializar o `VsBeatMap` no mesmo JSON v5 do `exportVsBeatMapJson` (hoje acoplado ao `AudioEngine`) e (3) gravar o resultado como edição manual com o fingerprint do VS. Os stems da IA já ficam em `cache/studio_tx/<songId>/` — o botão "Recalibrar com stems" pode reaproveitá-los sem nova separação.

#### "Re-scan cirúrgico de solo (Guitarra + Outros)"
Os solos são o pior trecho em todas as variantes (c. 34 do Kiss: 0 de 16 notas). Ideia: detectar os compassos de solo (densidade de notas agudas + energia do stem de guitarra), rodar o MuScriptor de novo só nesses trechos sobre a soma **Guitarra + Outros** do HTDemucs (o solo vaza para "Outros") com janelas alinhadas ao compasso, e trocar só as notas desses compassos. Exige medição contra os gabaritos (Kiss, Spring) antes de entrar; a 2ª passada da v6.4 no stem isolado, aplicada à música toda, piorou a guitarra (F1 0,852 → 0,307), por isso o recorte precisa ser só no solo. Sem mudança no motor de importação JNI.

### Etapa 7.5 — Auditoria Final, Manual v7.0 & Fechamento
- [x] **7.5.1 Varredura & Estresse:** código, JNI/C++, memória nativa, cancelamento, rotação e backup `.ZIP` (8 achados corrigidos — ver "v7.0 — Marco final"); estresse de áudio no aparelho fica no checklist do S25.
- [x] **7.5.2 Otimização de APK:** R8 + encolhimento de recursos no `assembleRelease` com `proguard-rules.pro` (JNI, ONNX Runtime, alphaTab); debug publicado sem mudança.
- [x] **7.5.3 Manual Oficial v7.0** (`MANUAL_STAGEREAPER.md` com o capítulo 10 — Aba Estúdio; o leitor offline do Perfil lê o mesmo arquivo).
- [x] **7.5.4 Fechamento na `main`:** `testDebugUnitTest`, `assembleDebug` e `assembleRelease` no CI com 0 avisos de Kotlin e C++ (`-Werror`); release **V7.0** com `marco_final: true`.

---

## FASE v7.1 — BLINDAGEM DE MOTORES, ATUALIZADOR, CAPTURA MIXADA, SETUP GENÉRICO, LAYOUT UNIVERSAL E EVOLUÇÕES DE ÁUDIO

> **Status (07/12/2026): Frentes 1, 2, 3, 4 e 6 implementadas e verdes no CI; Frente 5 com a base pronta (classes de
> janela + barra lateral), aguardando os prints para o ajuste tela a tela.** Aprovações do usuário: D1 (Cifra por notas
> transcritas se empatar/ganhar), D2 (Secrets já cadastrados), D3 (EQ do Mixer no Áudio Mixado), D4 (barra lateral em
> paisagem e telas largas). Resultados medidos em "Execução da v7.1" no fim desta seção.
> **Base:** `main` em `d17c8e8` (merge do PR #13, release **V7.0** `marco_final`).
> **Versão:** `stagereaper.versionName=7.1` só no fechamento (regra: X.0 = marco; rodadas = .1, .2…).
> **Restrições mantidas:** 4 relógios de áudio, `mRecLatencyTrimMs`, assinaturas JNI existentes (só funções novas),
> payload `.beatmap` v5, clique em semínima (1x) por padrão, 0 MB de modelos no Git.

### Ordem de execução proposta
1. **Frente 1** (prioridade #1 — corrige resultado e tempo da transcrição).
2. **Frente 2** (atualizador — precisa estar pronta antes de qualquer APK de teste das frentes seguintes, para que os
   testes no aparelho já atualizem por dentro do app).
3. **Frente 4** → **Frente 3** (o rótulo genérico da interface USB entra antes da chave Puro/Mixado na Gravação).
4. **Frente 5** (tela por tela, com prints).
5. **Frente 6** (a, depois b — ambas exigem bancada contra os gabaritos).

---

### FRENTE 1 (PRIORIDADE #1) — Blindagem estrita de motores & UI de seleção

#### 1.1 Diagnóstico (log real da v7.0 no S25)
**Configuração na tela:** Estúdio HD (6 stems), Teclado e Outros **desligados**, Cifra **ligada**, MuScriptor medium,
Guitarra/Baixo/Voz = MuScriptor, Bateria = ADTOF, Grade = Beat This! automático, Aceleração = CPU.
**Relatório:** `HPSS: parte harmônica de Guitarra antes do Basic Pitch.` e `Basic Pitch: 2 faixa(s) em 9.1 s · CPU (6 threads)`.

| # | Onde (arquivo : linha, `main` d17c8e8) | O que acontece | Efeito no log do S25 |
|---|---|---|---|
| A | `StudioTranscriber.kt:526–533` | O laço do HPSS roda para **toda** pista isolada de Guitarra/Teclado, **antes** de olhar o motor escolhido (`req.engines`). Só depende de `isolated` e da pista. | `HPSS: … Guitarra` com a guitarra no MuScriptor. O `guitar_harm.f32` gerado **não é usado por ninguém**: a guitarra está em `muDone` (pulada na linha 689) e a cifra lê o stem cru (linha 463, não passa por `bpPathOf`). CPU 100% desperdiçada. |
| B | `StudioTranscriber.kt:661` (`if (Part.CHORDS in req.parts) needBp.addAll(chordPaths)`) + `:463` (`chordPaths` do HD = guitarra, piano, baixo) + `:485` (filtro de stem vazio) | A **Cifra** usa o Basic Pitch por baixo dos panos para tirar o "piano-roll" dos acordes. O piano do Kiss é stem quase vazio e cai no filtro de −18 dB → sobram **guitarra + baixo = as 2 faixas**. | `Basic Pitch: 2 faixa(s) em 9.1 s`. É a origem das 2 faixas. |
| C | `StudioEngines.kt:33` (`else -> listOf(BASIC_PITCH)`) + `:50` (pré-ajuste da Cifra = Basic Pitch) + `StudioTranscribePanel.kt:414` (`filter { … options(it).size > 1 }`) | A Cifra (e Outros) recebe Basic Pitch no pré-ajuste, mas a linha **some** do "Motor por pista" porque tem só 1 opção. O motor está atribuído, porém **invisível** ao usuário. | Nenhuma pista visível em Basic Pitch, mas ele roda. |
| D | `StudioTranscriber.kt:662–663` (`guitarSide`) | Na fonte **VS completo** (MIX), o canal Lados (L−R) entra no Basic Pitch sempre que existe pista de Guitarra — sem checar se a guitarra está no MuScriptor. | Não ocorreu neste log (fonte HD), mas é o mesmo defeito na fonte MIX. |
| E | `StudioTranscriber.kt:536–554` | Com Voz = MuScriptor, o **PESTO roda antes** do MuScriptor, de forma especulativa (condição `it == PESTO \|\| it == MUSCRIPTOR`). Se o MuScriptor ouvir voz, os 22,5 s do PESTO são jogados fora. | Neste log o fallback era necessário (MuScriptor: Voz 0), mas a ordem está errada e o aviso de fallback não vai para o topo. |
| F | `StudioTranscribePanel.kt:301–327` + `:470–472` | Os chips verdes `Rede neural ADTOF ✓` / `Rede neural PESTO ✓` (e `Transkun (piano) ✓`, `:330–346`) alternam `neuralDrums`/`neuralVoice`, mas esses valores só são usados quando `engines[...]` é nulo — e o `applyPreset()` (`:129–131`) preenche **todas** as pistas na abertura. São **controles mortos** que parecem seleção ativa. Desligar "PESTO" no cartão não impede o PESTO de rodar. | Confusão relatada no print: ✓ de instalação × ✓ de seleção. |
| G | `StudioTranscriber.kt:503–507` (grade) | Para comparar `.beatmap` × Beat This!, o detector de ataques por energia (`StudioTranscribeNative.drums`) roda no stem de bateria. É medição da **Grade** (escolhida em "Grade rítmica"), não transcrição de pista. | Legítimo; passa a ser listado no relatório como parte da Grade. |

**Sobre "interferir nas notas":** a auditoria mostra que as 2 faixas do Basic Pitch alimentaram **só a cifra**
(`:799–819`); as notas de guitarra/baixo vieram 100% do MuScriptor e não foram tocadas pelo HPSS. O custo real foi
CPU/tempo (HPSS + 9,1 s de Basic Pitch) e um motor rodando sem o usuário ter escolhido — o que a v7.1 proíbe.

#### 1.2 Regra da v7.1 (trava absoluta)
1. **Só roda o que está no "Motor por pista".** Nenhum modelo/DSP de transcrição (Basic Pitch, HPSS, PESTO, ADTOF,
   Transkun, MuScriptor, detector por energia) é invocado para uma pista que não o tenha explicitamente atribuído.
2. **Cifra vira pista de verdade no "Motor por pista"**, com opções explícitas:
   - `Notas transcritas` — acordes tirados das notas já transcritas (guitarra + baixo + teclado, do motor que cada
     pista usou): **0 modelo extra**. Pré-ajuste proposto só se ganhar ou empatar na bancada (abaixo).
   - `Basic Pitch` — caminho atual (piano-roll dos stems). Fica como opção visível; se escolhido, aparece no relatório.
   - Linha da Cifra sempre visível quando a Cifra estiver ligada em "Gerar" (o filtro `size > 1` deixa de esconder
     pistas ligadas; pistas de 1 motor mostram o motor como chip único, sem esconder).
3. **HPSS** passa a ser etapa do motor Basic Pitch na Guitarra/Teclado isolados: só roda se aquela pista estiver em
   `Basic Pitch` (e o arquivo `_harm` só é gerado para quem vai consumi-lo).
4. **Lados (L−R) da fonte MIX** só entram no Basic Pitch se a Guitarra estiver em `Basic Pitch`.
5. **Fallback só depois do fato e só se o motor escolhido devolver 0 notas** (ou falhar/não couber):
   - Voz = MuScriptor → o PESTO roda **depois** do MuScriptor, só se a voz voltar vazia (hoje roda antes).
   - Teclado = MuScriptor vazio → Basic Pitch (regra da v6.3), agora registrado no topo.
   - MuScriptor que não coube → cadeia âmbar/vermelha da v6.8 (inalterada).
   - Todo fallback vira **linha marcada no topo do relatório** (`TxAlert`, âmbar), com pista, motor escolhido, motor
     usado e motivo — ex.: `Voz: MuScriptor devolveu 0 notas → PESTO (fallback)`.
6. **Relatório com bloco "Motores executados"** logo abaixo dos avisos: lista exata do que rodou, por pista, com tempo
   (inclui a medição de ataques da Grade). Fica fácil auditar o próximo log.

#### 1.3 Arquitetura da correção
- **`TxPlan` (novo, Kotlin puro, sem `Context`/JNI):** recebe pistas ligadas, fonte, motores por pista, pacotes
  instalados e devolve o plano imutável de execução (`List<Step>`: `Hpss(part)`, `BasicPitch(paths, purpose)`,
  `Pesto(part, mode = PRIMARY|FALLBACK)`, `Adtof`, `Energy`, `MuScriptor(parts)`, `Transkun`, `GridOnsets`).
- `StudioTranscriber.run` passa a **só executar o `TxPlan`**; os blocos 2a/2b/2) deixam de decidir sozinhos.
  Cada executor confere `plan.allows(step)` e lança `IllegalStateException` em violação (falha alta no debug).
- **UI:** `OptionalModelPack` separa **instalação** de **seleção**:
  - cartões de pacote (ADTOF, PESTO, Transkun, Beat This!, HTDemucs, MuScriptor): `Instalado · 9 MB` (texto/selo
    neutro, sem ✓ e sem cor de botão ativo) + `Apagar`; não instalado → `Baixar`.
  - os chips mortos `Rede neural ADTOF ✓` / `Rede neural PESTO ✓` / `Transkun (piano) ✓` são **removidos**;
    `neuralDrums`/`neuralVoice` saem do `StudioTranscribeChoice` (fonte única = `engines`).
  - o ✓ de seleção fica **só** nos chips do "Motor por pista" (e nas opções de fato: "Reaproveitar stems",
    "Recalibrar com IA", Aceleração, variante do MuScriptor).
  - apagar um pacote em uso troca o motor daquela pista pelo pré-ajuste e mostra aviso (hoje só o Transkun faz isso).

#### 1.4 Testes no CI (`TxPlanTest`, JVM, sem aparelho)
- Matriz: 4 fontes (MIX, STEMS, FAST, HD) × combinações de pistas ligadas × motores por pista → asserção de que o plano
  **não contém** nenhum passo de motor não atribuído (ex.: Guitarra/Baixo/Voz = MuScriptor + Cifra = Notas transcritas
  ⇒ zero `BasicPitch`, zero `Hpss`).
- Caso do log do S25 reproduzido literalmente (HD, Teclado/Outros off, Cifra on) ⇒ plano = HTDemucs(reuso), GridOnsets,
  MuScriptor{GUITAR,BASS,VOCALS}, Adtof, Pesto(FALLBACK) e nada mais.
- Fallback: PESTO aparece só como `FALLBACK` e só quando Voz = MuScriptor; Basic Pitch do Teclado só como `FALLBACK`.
- Executor com "espião": um `TxRuntime` falso registra chamadas; rodar o plano e conferir que cada chamada estava no plano.
- `TranscriptionChainTest` (gabaritos Kiss/Spring) continua verde — a saída de notas não pode mudar.

#### 1.5 Bancada (antes de escolher o pré-ajuste da Cifra)
Cifra `Notas transcritas` × `Basic Pitch` no Kiss e no Spring (acorde certo por meio-compasso contra a harmonia do
`.gp3`/`.mid`) e tempo no S25. Se `Notas transcritas` empatar ou ganhar ⇒ vira o pré-ajuste do Equilibrado/Estúdio HD;
se perder ⇒ o pré-ajuste segue Basic Pitch, **visível** no "Motor por pista".

#### 1.6 Critérios de aceite
- [ ] Com a configuração do print, o relatório **não** contém `HPSS` nem `Basic Pitch`; o bloco "Motores executados"
      lista só HTDemucs (reuso), Grade, MuScriptor medium, ADTOF e PESTO (fallback, em âmbar no topo).
- [ ] Tempo total menor que os 537 s da v7.0 no mesmo VS (HPSS + 9,1 s a menos) e notas de guitarra/baixo idênticas.
- [ ] Nenhum ✓ nos cartões de pacote; ✓ só no "Motor por pista" e nas opções reais.
- [ ] `TxPlanTest` + `TranscriptionChainTest` verdes no CI; 0 avisos Kotlin/C++.

#### 1.7 Descartes
- Manter o HPSS "para o caso de precisar": descartado (gera arquivo que ninguém lê).
- Rodar PESTO em paralelo ao MuScriptor para ganhar tempo: descartado (concorre por CPU/RAM com o MuScriptor e roda sem
  ser necessário quando ele ouve voz).
- Esconder a Cifra do relatório: descartado — o objetivo é transparência, não silêncio.

---

### FRENTE 2 — Atualizador automático funcional (sem conflito de assinatura)

#### 2.1 Diagnóstico
- `app/build.gradle.kts:48–58` **já** lê `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` do ambiente e
  assina o debug/release com eles — mas **nenhum workflow** (`build.yml`, `release.yml`) cria esse arquivo. Cada runner
  gera um `~/.android/debug.keystore` novo ⇒ cada APK publicado tem outra chave ⇒ o Android recusa a atualização
  ("App não instalado").
- `StageAutoUpdater.kt:330–370` instala por `Intent.ACTION_INSTALL_PACKAGE` (obsoleto desde a API 29) com fallback
  `ACTION_VIEW`; não confere integridade, pacote, versão nem certificado do APK baixado; o motor Oboe continua aberto
  quando o instalador assume.

#### 2.2 Plano
1. **Chave fixa (uma vez, fora do repositório):** gerar `stagereaper-release.jks` (RSA 4096, validade 30 anos), guardar
   cópia offline, cadastrar os Secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` e a Variable
   `SIGNING_CERT_SHA256` (impressão digital pública).
2. **Workflows (`build.yml`, `release.yml`):** passo que decodifica `KEYSTORE_BASE64` em `$RUNNER_TEMP/release.jks` e
   exporta `KEYSTORE_PATH`; o `release.yml` **falha** se o segredo faltar (nunca publica com chave temporária). Depois do
   build: `apksigner verify --print-certs` e comparação com `SIGNING_CERT_SHA256`; publica junto `app-debug.apk.sha256`.
   PRs de fork (sem segredos) seguem compilando com chave temporária, sem publicar.
3. **`build.gradle.kts`:** manter os nomes de variável existentes; `KEYSTORE_PATH` continua sendo a entrada (o workflow
   o gera a partir do `KEYSTORE_BASE64`). Nada de senha no Git.
4. **`StageAutoUpdater` → `PackageInstaller.Session`:**
   - antes de instalar: SHA-256 do arquivo = `.sha256` do Release; `getPackageArchiveInfo(GET_SIGNING_CERTIFICATES)`
     ⇒ `packageName` igual, `versionCode` maior que o instalado e certificado igual ao do app instalado (senão: mensagem
     clara e nada é instalado);
   - bloqueia a atualização durante gravação (WAV/Vídeo) e transcrição em andamento;
   - fecha com segurança o motor de áudio (para VS/Click/gravação, `stop`/`close` dos streams Oboe pelo
     `NativeAudioBridge`, sem mudar assinaturas JNI) e só então `session.commit()`;
   - `PendingIntent` de status: `STATUS_PENDING_USER_ACTION` abre a confirmação do sistema; sucesso/erro aparecem no
     card "Versão Instalada"; `setRequireUserAction(USER_ACTION_NOT_REQUIRED)` (API 31+) quando o app já for o
     instalador de origem.
5. **Transição v7.0 → v7.1 (documentada no Manual e no Release):** a V7.0 foi assinada com chave temporária, então a
   **v7.1 exige uma última instalação manual**: (1) Perfil → **Exportar Backup .ZIP** e copiar para fora do app;
   (2) desinstalar a V7.0 (o Android apaga os dados do app ao trocar de chave); (3) instalar a V7.1; (4) **Restaurar
   .ZIP**. A partir da V7.1, todas as atualizações passam por dentro do app.

#### 2.3 Critérios de aceite
- [ ] Dois builds consecutivos do CI com o mesmo `SIGNING_CERT_SHA256`.
- [ ] No aparelho: V7.1 → V7.1.x (build de teste) atualiza por dentro do app, sem "App não instalado", com dados mantidos.
- [ ] APK corrompido/trocado/de outra chave é recusado com mensagem, sem abrir o instalador.
- [ ] Atualizar com VS tocando: o áudio para limpo (sem estalo/travamento) antes do instalador.

#### 2.4 Descartes
- Commitar o `.jks` (mesmo cifrado): descartado.
- Instalação silenciosa sem confirmação do usuário: impossível fora de Device Owner; não entra.

---

### FRENTE 3 — Captura da interface USB: `Áudio Puro` × `Áudio Mixado`

#### 3.1 Diagnóstico
`AudioEngine.cpp:3233–3305` (callback de entrada): a entrada passa por Ganho → HPF → EQ de 3 bandas (100 Hz / 1 kHz /
8 kHz) → Gate → Compressor → Limiter (clamp a −1,5 dBFS) e **esse mesmo sinal** alimenta monitor do app, afinador,
detector de batida e gravação (somado ao VS/Click do barramento). Hoje não existe gravação "crua" nem reverb.

#### 3.2 Plano
- **Chave rápida na Gravar** (e no popover Áudio/Sync do Vídeo): `Áudio Puro` (**padrão**) | `Áudio Mixado`, travada
  durante a gravação, persistida e no backup.
- **Áudio Puro = bypass total na gravação:** o WAV/vídeo recebe a entrada da interface sem ganho, EQ, dinâmica, reverb ou
  limiter (só a conversão para 16 bits, como hoje). Monitor do app, afinador e detector seguem usando a cadeia do Mixer.
- **Áudio Mixado = cadeia exclusiva da gravação** (instância própria, estado separado, nada volta ao fone):
  EQ de 3 bandas (Grave / Médio / Agudo) → **Reverb/Sala** (estilo Freeverb: 8 combs + 4 allpass por canal, buffers
  alocados fora do callback, sem alocação/lock no áudio; controles Mix e Tamanho da sala) → soma com VS/Click (se
  ligados) → **Limiter de segurança −1 dB** com envelope (ataque ~1 ms, release ~80 ms, não o clamp atual).
- **Decisão pendente (D3):** a EQ do Mixado reaproveita os valores da EQ do Mixer (um lugar só para ajustar —
  **recomendado**) ou tem EQ própria na Gravar (independente do monitor)?
- O alinhamento de latência (`recPaired`, `mRecLatencyTrimMs`) não muda: o processamento entra antes da soma e não
  acrescenta atraso (reverb sem pré-delay obrigatório; limiter sem lookahead).
- CPU: medir o callback no S25 (orçamento < 15% do período do buffer) com o HUD.

#### 3.3 Critérios de aceite
- [ ] `Áudio Puro`: WAV bit-a-bit igual à entrada (teste nativo com sinal sintético: senoide/impulso).
- [ ] `Áudio Mixado`: pico ≤ −1 dBFS com entrada a +6 dB; cauda de reverb no WAV e no áudio do vídeo.
- [ ] Nenhuma mudança no que sai no fone/interface durante a gravação; sem xruns novos no S25.
- [ ] Sincronia VS/Click × entrada igual à v7.0 (mesma medição de latência).

#### 3.4 Descartes
- **Reverb de volta no fone da interface durante a gravação:** descartado — somaria latência e eco por cima do
  monitoramento direto analógico da interface.
- Reverb por convolução (IR): descartado na v7.1 (custo de CPU e memória no callback).

---

### FRENTE 4 — Setup genérico + editável no Perfil

#### 4.1 Diagnóstico (nomes fixos de hardware pessoal no app)
`MainActivity.kt:217/232/460/2783/2791/3718/3901/4518`, `StageMixerToolsScreen.kt:247`, `VideoTabScreen.kt:281`,
`StageStudioExtensions.kt:447`, `StageManualScreen.kt:461` e o Manual (seções 2 e 5): "Direto Momix", "Mic S25",
"Modo Celular S25", "Joyo Momix / XR12"… Os nomes dos presets do Mixer são **chaves persistidas** (prefs e backup JSON).

#### 4.2 Plano
- Rótulos funcionais: **Aparelho** (nome de `Build.MODEL`), **Interface USB** (nome real por
  `AudioDeviceInfo.productName`, já lido em `StageStudioExtensions.kt:441`), **Saída Principal / Mesa L-R**, **In-Ear**.
- Presets renomeados com migração: `Direto Momix → Direto (Interface USB)`, `Mic S25 → Mic do Aparelho`
  (`Show In-Ear` e `Bateria Kit` ficam). Mapa de compatibilidade na leitura de prefs **e** na restauração de backups
  antigos (.ZIP/.JSON da v7.0 continuam restaurando).
- **Perfil → "Meu Equipamento / Setup"** (campos editáveis): apelido do aparelho, interface USB (nome detectado +
  apelido), mesa/saída principal, monitoramento (in-ear/fone/caixa), instrumento/função na banda, observações. Cada
  integrante configura o próprio celular; vai no `.JSON` e no `.ZIP` (`setup` com versão de esquema).
- Os rótulos da UI usam o apelido quando existir; sem apelido, o nome detectado; sem nada, o rótulo funcional.
- Manual: exemplos de hardware viram "ex.: interface USB de 2 canais / mesa digital", sem marcas como padrão.

#### 4.3 Critérios de aceite
- [ ] `grep` sem "Momix", "S25", "X12/XR12" em textos de UI (números de bancada no Cronograma continuam citando o S25).
- [ ] Backup da v7.0 restaura com o preset certo; backup da v7.1 leva o Setup.
- [ ] Interface conectada mostra o `productName` real.

---

### FRENTE 5 — Layout universal (celulares e tablets, retrato e paisagem)

#### 5.1 Plano
- Classes de janela pelo `material3-adaptive` (`currentWindowAdaptiveInfo()` → `Compact` / `Medium` / `Expanded`, largura
  e altura), expostas por um `CompositionLocal` único (`LocalStageWindow`) — funciona com `configChanges` na Activity,
  pois recalcula a cada mudança de configuração.
- `enableEdgeToEdge()` + `WindowInsets.safeDrawing`/`displayCutout` em cada tela (câmera frontal, barra de gestos,
  barra de status em paisagem).
- Navegação: barra inferior em Compact; `NavigationRail` lateral em Medium/Expanded e em paisagem de celular (libera
  altura); diálogos grandes (Transcrever, Editar) em painel lateral/duas colunas no Expanded.
- Sem `dp` fixo calibrado para o S25: larguras máximas de conteúdo, grades adaptativas, texto com `sp`.
- **Tela por tela, com prints reais** (ordem): Palco → Mixer → Setlist → Afinador → Gravar → Vídeo → Estúdio →
  Perfil/Manual → diálogos. Cada tela só fecha com os prints aprovados.
- Sem reestruturar o `MainActivity.kt` (4.767 linhas): mudanças locais por tela.

#### 5.2 Critérios de aceite
- [ ] Matriz: celular retrato, celular paisagem, tablet 7–8" (Medium) e tablet 10–12" (Expanded) em retrato e paisagem —
      nada cortado, nada sob a câmera/barras, alvos de toque ≥ 48 dp.
- [ ] Emulador de tablet no CI (screenshot com Paparazzi/Roborazzi das telas principais) — avaliar custo antes.

---

### FRENTE 6 — Evoluções cirúrgicas de áudio

#### 6a) Recalibrar BPM / Tempo 1 com stems
- Função JNI **nova** (sem tocar nas existentes): `analyzeStemsBeatMap(drumsPath, bassPath?, sampleRate, forceVariable,
  sixEightPref) → String` que lê os `.f32` já salvos em `cache/studio_tx/<songId>/neural_*` (bateria 44,1 kHz
  `drums_44k.f32` + baixo opcional), chama `SmartBeatFlywheel::analyzeVsPcm` (já aceita `sampleRate`) e serializa no
  **mesmo JSON v5** (extrair o serializador de `AudioEngine::exportVsBeatMapJson` para função livre, sem mudar saída).
- Não troca a faixa carregada no motor; o resultado é gravado como **edição manual** com o fingerprint do VS e só
  substitui o `.beatmap` depois da confirmação do usuário (mostrar antes × depois: BPM, compasso, Tempo 1).
- Botão `Recalibrar com stems` no Setlist/Estúdio só aparece quando há stems em cache para aquele VS (sem separar de novo).
- Aceite: músicas da bancada (Kiss, Spring, A Vila, 3/4, 6/8) — BPM e Tempo 1 iguais ou melhores que o `.beatmap`
  atual; teste JVM do serializador (JSON v5 byte-a-byte igual ao do motor para o mesmo mapa).

#### 6b) Re-scan cirúrgico de solo (Guitarra + Outros)
- Usuário marca compassos de solo no Estúdio (faixa de compassos); só esses trechos (+ 1 compasso de margem, janelas
  alinhadas ao compasso) passam de novo pelo MuScriptor sobre a soma **Guitarra + Outros** do HTDemucs HD.
- Troca só as notas de guitarra dentro dos compassos marcados; fora deles nada muda (teste de igualdade).
- Aceite: solo c. 34 do Kiss (0/16 hoje) e solos do Spring melhoram na bancada; restante da guitarra idêntico.
- **Descarte mantido:** segunda passada na música inteira (v6.4: F1 0,852 → 0,307).

---

### Decisões que precisam do OK do usuário
- **D1 (Frente 1):** Cifra com motor `Notas transcritas` (0 modelo extra) como pré-ajuste, condicionado à bancada 1.5?
- **D2 (Frente 2):** gerar a chave fora do repositório e cadastrar os 4 Secrets + `SIGNING_CERT_SHA256`
  (passo a passo será entregue; a chave nunca passa pelo chat).
- **D3 (Frente 3):** EQ do `Áudio Mixado` = EQ do Mixer (recomendado) ou EQ própria da Gravação?
- **D4 (Frente 5):** NavigationRail em paisagem de celular, ou manter barra inferior em todos os celulares?

### Checklist da v7.1
- [x] **7.1.0** Auditoria de código (Frente 1: causa raiz por arquivo e linha) e plano das 6 frentes registrados.
- [x] **7.1.1** Frente 1 — `TxPlan`, trava de motores, Cifra no "Motor por pista", UI Instalado/Apagar, `TxPlanTest`.
- [x] **7.1.2** Frente 2 — chave fixa no CI, `PackageInstaller.Session`, validação do APK, parada segura do Oboe.
- [x] **7.1.3** Frente 4 — rótulos genéricos, migração de presets, "Meu Equipamento / Setup" no Perfil e no backup.
- [x] **7.1.4** Frente 3 — `Áudio Puro` / `Áudio Mixado` (EQ do Mixer + Reverb + Limiter −1 dB só na gravação).
- [ ] **7.1.5** Frente 5 — base pronta (`StageWindow`, `LocalStageWindow`, barra lateral); ajuste tela a tela aguardando prints.
- [x] **7.1.6** Frente 6a — Recalibrar BPM / Tempo 1 com stems (aplica só após confirmação).
- [x] **7.1.7** Frente 6b — Re-scan cirúrgico de solo (código + testes; **medição no S25 pendente**, ver abaixo).
- [x] **7.1.8** Fechamento — Manual v7.1, `versionName=7.1` (`versionCode` 701), PRs #15 → #14 → `main` e Release **V7.1** (sem `marco_final`) em 08/12/2026, com OK do usuário.
- [x] **7.1.9** Blindagem antes de mesclar o PR #14 — A1–A7 + M5 (aprovados) e M1, M2, M7 (incluídos a pedido do
  usuário). Código e testes no CI verdes (PR #15). **Pendente pós-release:** teste físico de A1 e A7 no Galaxy S25 com a
  interface USB (cabo puxado gravando), quando o usuário estiver com ela.

### Execução da v7.1 (07/12/2026)

#### Frente 1 — o que mudou
- `StudioTxPlan.kt` (`TxPlan`): plano imutável montado do "Motor por pista" antes de ler qualquer áudio; o
  `StudioTranscriber` consulta o plano antes de cada motor e registra o que rodou (`Ledger.ran` lança se o passo não
  estiver no plano). HPSS e Basic Pitch só nas pistas em que o Basic Pitch é o motor (ou reserva declarada após falha);
  Lados (L−R) só com Guitarra no Basic Pitch; PESTO depois do MuScriptor; Transkun antes do Basic Pitch.
- Cifra no seletor: `Notas transcritas` (padrão) | `Basic Pitch`. `NoteChords.pianoRoll` monta o mesmo piano-roll
  [quadros × 88] no relógio do Basic Pitch e usa o mesmo decodificador C++ (`chordsPerBeat`) + `CifraHarmony.stabilize`.
- Relatório: reservas usadas em âmbar no topo + bloco "Motores executados". Cartões de pacote: `Instalado` + `Apagar`.
- CI: `TxPlanTest` (matriz das 4 fontes × 5 conjuntos de pistas × todas as combinações de motor × pacotes disponíveis
  ou não × com/sem VS; caso exato do S25), `NoteChordsTest`.

#### D1 — bancada da Cifra (VS "Creatures of the Night" enviado pelo usuário, `tools/transcribe-lab/v71/`)
VS → HTDemucs HD (Release `models-v1`, mesma cadeia C++ do app) → Basic Pitch do próprio APK V7.0 (SHA-256 conferido) nos
stems de guitarra + baixo (piano vazio descartado, como no app). Notas transcritas = notas do MuScriptor medium salvas
na bancada (fixtures do CI). Referência = a mesma cadeia de acordes sobre as notas do gabarito `.gp3` (guitarra + baixo).
Alinhamento MP3 × VS: −14 ms (87% dos golpes de bateria a < 25 ms). 480 batidas com acorde no gabarito.

| Fonte da cifra | Raiz certa | Acorde exato | Acorde (power = maior) | Custo |
|---|---|---|---|---|
| **Notas transcritas (guitarra + baixo)** | **97,9–98,3%** | **95,9–96,3%** | **97,9–98,3%** | 0 modelo extra |
| Notas transcritas (só guitarra) | 91,7–95,9% | 90,4–95,0% | 91,7–95,9% | 0 |
| Basic Pitch (stems HD) | 92,9–95,4% | 2,1–2,9% | 83,3–83,4% | 2 faixas, 6,3 s (S25: 9,1 s) |

(intervalo = as duas fases possíveis do meio-compasso). O Basic Pitch acerta a raiz, mas marca os power chords como
maior/menor (terça fantasma dos harmônicos da distorção). **Decisão (D1): `Notas transcritas` vira o padrão**;
`Basic Pitch` fica como opção manual. Limite: 1 música com gabarito de guitarra; a referência passa pela mesma cadeia
de acordes (favorece quem entrega notas limpas) — reavaliar com outra música com cifra conferida.

#### Frente 2 — atualizador
- `build.yml`/`release.yml`: `KEYSTORE_BASE64` decodificado em `$RUNNER_TEMP`, `keytool` confere alias/senha, impressão
  digital SHA-256 do certificado vira a referência; `apksigner verify --print-certs` tem de bater (debug e release
  R8). O Release **falha** sem os Secrets e publica `app-debug.apk.sha256`. Variável opcional `SIGNING_CERT_SHA256`
  trava contra troca acidental da chave.
- `StageApkInstaller.kt`: `ApkCheck` (SHA-256 do Release, pacote, versionCode maior, certificado igual ao instalado) →
  `PackageInstaller.Session` com `InstallStatusReceiver` (confirmação do sistema, erros legíveis, motor reaberto se
  falhar). Bloqueia durante gravação/transcrição; para VS/Click e fecha o Oboe antes do commit. `ApkCheckTest`.
- Transição: V7.0 (chave temporária) → V7.1 exige Backup .ZIP → desinstalar → instalar → restaurar (Manual, cap. 11).

#### Frente 3 — Áudio Puro × Áudio Mixado
`RecFx.h` (callback de entrada, tudo pré-alocado): Puro = amostra da interface sem processamento (bit-exato: 0 de
9.363 amostras de teste diferentes); Mixado = saída da cadeia do Mixer → Reverb (Freeverb 8 combs + 4 allpass, até
96 kHz) → soma VS/Click → Limiter −1 dBFS com envelope (ataque 1 ms, release 80 ms) e teto garantido (+6 dBFS de
entrada → pico 0,8913 = −1,0 dBFS). NaN/Inf viram silêncio antes do estado do reverb. Monitor/afinador continuam na
cadeia do Mixer. Chave na Gravar e no Vídeo, travada durante a gravação, no backup. Teste nativo no CI (`app/src/test/cpp`).

#### Frente 4 — setup genérico
`GearSetup` dentro do perfil (backup .JSON/.ZIP), `GearLabels` (nome real da interface via `productName`, apelido do
Setup, "INTERNO" no lugar de "S25"), presets `Direto (Interface USB)` / `Mic do Aparelho` com migração dos nomes da
V7.0 (`SetupMigrationTest`, inclusive um `workspace.json` v12 da V7.0). Manual sem marcas como padrão.

#### Frente 6a — Recalibrar BPM / Tempo 1 com stems
`StemBeatMap.h` + `nativeTxStemBeatMap` (função JNI nova): bateria 44,1 kHz (+ baixo a −6 dB) → 48 kHz →
`SmartBeatFlywheel::analyzeVsPcm` → `.beatmap` v5 (`lastAction: "stems"`). Aplicado só após "Aplicar ao .beatmap", pelo
mesmo caminho da revisão manual (o motor recusa mapa de outra faixa).

| Kiss (MP3 do usuário) | BPM | Tempo 1 | Batidas do `.beatmap` a < 30 ms |
|---|---|---|---|
| `.beatmap` do Palco | 121,393 | 1,520 s (cai no tempo 4 — o erro que a v6.7 corrige na transcrição) | — |
| **Stems (bateria HD)** | **121,460** | **0,086 s** (início de compasso: 1ª nota do gabarito em 2,023 s = 4 tempos depois) | **97,3%** (mediana 12,9 ms) |

#### Frente 6b — re-scan cirúrgico de solo
`StudioSoloRescan.kt` + passo `MUSCRIPTOR_SOLO` no plano (só com compassos marcados, Guitarra = MuScriptor e fonte
Estúdio HD): MuScriptor de novo só nas janelas dos compassos (+1 compasso de contexto) sobre Guitarra + Outros; troca só
as notas que começam dentro dos compassos marcados (`SoloRescanTest`). **Pendente:** medição do ganho no solo c. 34 do
Kiss no S25 (a bancada do MuScriptor em Python depende do pacote externo do modelo, fora deste ambiente). Como só roda
quando o usuário marca compassos, nada muda para quem não usa.

#### Frente 5 — base responsiva
`StageWindow` (limites do Material 3: 600/840 dp de largura, 480 dp de altura), `LocalStageWindow` no `setContent`,
`StageNavRail` (barra lateral de 84 dp com safe areas, alvos ≥ 48 dp) em paisagem e telas largas; barra inferior só
no celular em pé (D4). `StageWindowTest`. Ajuste fino por tela: aguardando prints.

### ETAPA 7.1.9 — Blindagem antes de mesclar o PR #14 (aprovada em 07/12/2026)

Origem: auditoria somente-leitura da v7.1 (relatório entregue). Branch `claude/v7.1.9-blindagem`, criada a partir do
PR #14. Nada do motor Oboe (4 relógios, `mRecLatencyTrimMs`, JNI existente) nem da cadeia de transcrição foi trocado:
os itens abaixo são guardas em volta do que já funcionava.

| Item | Prioridade | O que faz | Onde | Teste |
|---|---|---|---|---|
| **A1** | alta | Interface USB puxada durante a gravação: a gravação **para e salva** até o ponto da queda (aviso vermelho); a detecção é imediata no `onAudioDevicesRemoved` (entrada USB), e o reinício do motor saiu da thread principal | `MainActivity` (hot-plug) | S25 (roteiro) |
| **A2** | alta | WAV órfão (app morto gravando): na abertura, o tamanho do cabeçalho é recalculado pelo arquivo; WAV vazio é apagado; WAV que não é do app não é tocado | `StageWavFiles.kt` (`WavFiles.repair/repairAll`) | `WavFilesTest` |
| **A3** | alta | Restauração do Backup .ZIP em duas fases: valida diretório central, `workspace.json`, espaço livre e CRC numa pasta temporária; **só depois** troca os arquivos. ZIP truncado = nada alterado | `StageBackupRestore.kt` | `BackupRestoreTest` |
| **A4** | alta | Importar VS bloqueado enquanto outro VS ainda está sendo importado (toque duplo não duplica nem corrompe) | `MainActivity` (`vsImportBusy`) | — |
| **A5** | alta | Cancelar a atualização devolve exatamente o IN/OUT que estava aberto (VS/Click não voltam a tocar sozinhos) | `StageApkInstaller.kt` (`AudioQuiescer`) | `AudioQuiescerTest` |
| **A6** | alta | Re-scan de solo usa a **mesma origem** da partitura, inclusive com acorde antes da 1ª nota (função única `TxScoreBuilder.originQuarter`) | `StudioTranscriber.kt`, `StudioSoloRescan.kt` | `A6OriginTest` |
| **A7** | alta | Banner de vídeo/gravação na queda do USB + estado de entrada/saída recalculado após o reinício do motor | `MainActivity` | S25 (roteiro) |
| **M5** | média | Fim do marcador duplo ("•   ·") no bloco "Motores executados" do relatório | `StudioTranscribePanel.kt` | — |
| **M1** | média | Queda do app: `UncaughtExceptionHandler` grava `files/crash/last_crash.txt` (sem internet), fecha o motor; na abertura seguinte o app abre em modo seguro (sem splash e sem HUD nesta sessão) e mostra o aviso com "Compartilhar registro" | `StageCrashGuard.kt` | `CrashGuardTest` |
| **M2** | média | WAV dividido automaticamente ao chegar a 2 GB − 1 MB: fecha a parte 1 e abre `_parte2.wav` sem cortar a gravação nem perder amostra | `WavSplitWriter` | `WavFilesTest` |
| **M7** | média | Se o fechamento do cabeçalho falhar, aviso explícito ("será reparado automaticamente na próxima abertura") — o A2 conserta | `StageStudioExtensions.recordAudioLoop` | `WavFilesTest` (reparo) |
| M4 | (junto do M2) | Um único buffer reaproveitado no laço de gravação (menos coleta de lixo) | `recordAudioLoop` | — |

**Vídeo na queda do USB:** só o aviso vermelho (a câmera continua gravando com o microfone que sobrar); documentado no
Manual.

**Critério de aceite:** CI verde (testes nativos + JVM + APK assinado com o certificado fixo) — cumprido. Por decisão do
usuário (08/12/2026), a V7.1 foi publicada antes do teste físico; A1/A7 com a interface USB no Galaxy S25 ficam
anotados para conferência assim que ele estiver com ela (roteiro entregue no chat).

---

## FASE v7.2 — ESTÚDIO DE ESTUDO (aprovada em 07/12/2026; concluída em 08/12/2026)

> **Status (08/12/2026):** 7.2.1 a 7.2.4 concluídas na branch `claude/v7.2-estudio` (PR #16), CI verde
> (testes nativos no host + JVM + APK debug/release com a chave fixa). `versionName=7.2` (`versionCode` 702).
> **Pendências só de aparelho** (não bloqueiam): tempo de geração dos stems no S25 (HD × Rápido), audição de
> Mute/Solo/A-B e teste físico de A1/A7 da 7.1.9 com a interface USB.

### Checklist da v7.2
- [x] **7.2.1** Mixer de stems (mmap, resíduo em Outros, Volume/Mute/Solo, limiter −1 dBFS, geração sob demanda, cache no Perfil).
- [x] **7.2.2** Recursos de estudo (Count-in, Speed Trainer, Pitch ±6, editor rápido na TAB, chave A/B).
- [x] **7.2.3** Layout universal + botões, submenus e animações (sem esperar prints: varredura no código + teste geométrico).
- [x] **7.2.4** Fechamento: versão 7.2, Manual, README, cronograma, limpeza do Actions e relatório.

### Descartes medidos (aprovados — não voltam sem fato novo)
- **SwiftF0** e **ROSVOT** (voz): não superaram o decodificador atual na bancada.
- **Pré-filtros** 4 kHz / 75 Hz / 35 Hz antes da transcrição: sem ganho medido.
- **Trava de oitava ±12**: piorou mais do que corrigiu.
- **Nova quantização do MuScriptor** (INT8/FP16): sem ganho que pague o risco.
- **Detecção de Bend / Slide / Palm Muting**: fora (precisão insuficiente medida).

### 7.2.1 — Mixer de stems no Estúdio
- Stems mapeados fora do heap (memória mapeada), mixados no motor nativo.
- **Pista residual** (mix − soma dos stems): com todos os faders em 0 dB, o resultado é o VS original.
- Soft-limiter em −1,0 dBFS na soma.
- **Geração sob demanda** dos stems em 48 kHz (só quando o usuário abre o mixer de stems daquela música).
- **Limpar cache de stems** no Perfil (mostra o espaço ocupado).

#### Execução da 7.2.1 (08/12/2026, branch `claude/v7.2-estudio`)
- **Geração sob demanda** (`StudioStems.generate`): HTDemucs do pacote instalado (Rápido 4 stems ou HD 6 stems) com
  saída **estéreo em fluxo** (`DemucsJob::setStereoSink` — trecho definitivo direto para o arquivo, sem a música
  inteira em estéreo na RAM; a saída mono da transcrição não muda) → 44,1 → 48 kHz com os quadros exatos do VS
  (`buildPlaybackStems`, uma fonte por vez) → **"Outros" = VS − soma dos demais**, em blocos. A mesma separação
  preenche o cache da transcrição (a próxima transcrição com "reaproveitar stems" não separa de novo).
- **Motor** (`StemMix.h`, `StemBus` dentro do `StudioRuntime`): stems s16le estéreo 48 kHz mapeados com `mmap`
  (`MAP_POPULATE` + `MADV_WILLNEED`), publicados por ponteiro atômico e liberados 3 s depois, fora do áudio.
  Mesmo playhead e mesma interpolação do VS; na velocidade de estudo os stems entram no mesmo Signalsmith Stretch.
  Volume 0–150%, Mute e Solo atômicos com rampa de 10 ms; limiter de pico −1,0 dBFS sem latência só na mistura.
- **Bit-exato:** com tudo a 100% (sem Mute/Solo) o callback toca o próprio VS — mesmo caminho da v7.1, sem limiter.
  Fora do Estúdio (`resetToStage`) a chave desliga e os mapas são liberados: o Palco nunca toca stems.
- **Tela:** Estúdio → menu → **Mixer de stems** (gerar, chave Stems × VS original, faixas com Volume/M/S, "Zerar
  (100%)", apagar os stems da música); mistura salva por música. Perfil → **Limpar cache de stems** (mostra os MB).
- **Testes no CI:** `stemmix_test` (soma = VS em todas as amostras, caminho bit-exato, rampa de 10 ms, Solo, teto de
  150%, limiter ≤ −1 dBFS, troca de conjunto sem liberar cedo), `stembuild_test` (saída estéreo do Demucs em fluxo
  reconstrói a fonte e não muda a mono; 44,1 → 48 kHz com soma = VS e stems alinhados), `StudioStemsTest` (cache
  inválido se o VS mudar ou um stem estiver cortado; mistura salva; ímã em 100%).
- **Pendente no aparelho:** tempo de geração no S25 (HD × Rápido) e audição Mute/Solo com o VS tocando.

### 7.2.2 — Recursos de estudo
- Count-in de 1 compasso.
- Speed Trainer: +5% por volta até o teto escolhido.
- Pitch Shift (Signalsmith Stretch) **só no Estúdio** (o Palco não muda).
- Tocar na nota da TAB abre o seletor corda/casa.
- Chave A/B: stem real × synth.

#### Execução da 7.2.2 (08/12/2026)
- **Count-in de 1 compasso** (`StudioStudy.h` → `CountInClick` no `StudioRuntime`): o Play arma N batidas e o
  callback SEGURA o playhead do VS parado enquanto toca o clique (1ª acentuada); na última amostra o VS parte do
  ponto exato do Play — nada pulado, nada cortado, e os 4 relógios não mudam (o VS só não anda durante a contagem).
  Andamento: semínima do `.beatmap` na posição do Play ÷ velocidade de estudo; compostos (6/8…) em semínima pontuada.
  Medido no teste: 4 batidas de 0,5 s = 96 000 amostras exatas; cancelável.
- **Speed Trainer** (`StudyTools.SpeedTrainer`): Início/Teto em passos de 5% (40–120%), +5% a cada volta B → A do
  loop A–B, para no teto. A volta é detectada pela tela (`loopWrapped`), seek manual não conta.
- **Pitch −6…+6 semitons**: transposição pelo mesmo Signalsmith Stretch do Estúdio (`transposeFactor`, compensando
  saída ≠ 48 kHz), vale para VS e stems; o synth transpõe junto (bateria não). Medido: 440 Hz +5 st → 588 Hz
  (esperado 587). `resetToStage` volta a 0 → Palco intacto (varispeed).
- **Editor rápido na TAB** (chave "✎ Editor rápido TAB"): tocar numa nota abre corda ↑/↓ (mesma nota, casa
  recalculada, corda ocupada bloqueada) e casa ±1; grava via `StudioEditor.moveNote` (com Desfazer).
- **Chave A/B**: A = só o stem da pista exibida (Solo temporário, sem mexer na mistura salva); B = só a pista da TAB
  no synth (VS mudo). Mapeamento pista → stem por nome/programa GM/bateria (`stemForTrack`).
- **Testes:** `studystudy_test` (host) e `StudyToolsTest` (JVM: progressão do trainer, voltas, count-in por compasso,
  limites do pitch, corda/casa na TAB e edição numa partitura real do alphaTab, mapeamento A/B).

### 7.2.3 — Layout universal + botões e animações tela a tela
Depois do fechamento da v7.1, com os prints do usuário em pé e deitado (continua a Frente 5). Já anotados pelos prints
da aba **Gravar**:
- **REC sempre visível**, mesmo com o painel `Áudio Mixado` aberto.
- Nome completo do `StageRec_AAAAMMDD_HHMMSS.wav` sem cortar a hora.
- Mais espaço entre a lixeira e os botões de editar/compartilhar.

#### Execução da 7.2.3 (08/12/2026 — sem prints: varredura no código)
- **`StageLayout`** (Kotlin puro): todas as decisões vêm da classe da janela (`LocalStageWindow`) — cabeçalho
  compacto por ALTURA compacta (tablet deitado usa o completo), painel lateral do Estúdio deitado ou em tela ≥ 840 dp
  (largura 236/320 dp que nunca deixa a partitura < 300 dp), duas colunas em Gravar/Palco/Mixer pela largura útil,
  vídeo lado a lado pela largura. `isLandscape` saiu do Estúdio, do Mixer, do cabeçalho e do `AdaptivePaneLayout`
  (a câmera continua seguindo a orientação física). Conteúdo com `WindowInsets.safeDrawing` nas laterais.
- **Gravar:** REC logo abaixo do visor (e antes dele em altura compacta) → visível mesmo com o Áudio Mixado aberto;
  nome inteiro em linha própria; lixeira afastada (24 dp + divisória), contorno vermelho e confirmação.
- **Botões:** ações principais ≥ 56 dp com trava contra toque duplo (REC, Tocar VS, Play/Pause do Estúdio,
  Transcrever, Aplicar ao .beatmap, Atualizar, Gerar stems); destrutivas com contorno vermelho e confirmação
  (excluir gravação/VS, remover banda, apagar/limpar stems, descartar mapa); submenus com resumo do valor e seta que
  gira 180° com borda destacada aberta; animações 120–180 ms, desligadas com "Remover animações" do sistema.
  Barra de baixo do Estúdio em pé rola sozinha e não passa de 45% da altura.
- **Testes:** `StageLayoutTest` — 8 janelas (360×800, 800×360, 412×915, 915×412, 673×841, 841×673, 800×1280,
  1280×800) × 5 telas (Gravar, Estúdio, Palco, Mixer, diálogos): nada fora da área útil, nada sobreposto, ações
  principais ≥ 56 dp, REC na primeira tela. É um teste geométrico das regras (as mesmas que as telas usam), não um
  print de pixels.

### 7.2.4 — Fechamento
Bancada, Manual v7.2 e Release **V7.2**.

#### Execução da 7.2.4 (08/12/2026)
- `versionName=7.2` (`versionCode` 702); Manual (embutido no APK) com Mixer de stems, ferramentas de estudo e
  layout adaptativo; README e este cronograma.
- **GitHub Actions:** 174 artifacts (3,66 GB, todos `StageReaper-S25-APK` de builds antigos) → 1 (o build verde
  mais recente, 31 MB). Os 26 Releases (V7.1, V7.0, models-v1…v6, soundfonts…) conferidos antes/depois: idênticos.
  `build.yml`: `retention-days: 2` + passo que apaga os APKs de builds anteriores após o upload (permissão
  `actions: write` só para isso).
- Descartes medidos de 07/12 mantidos fora; núcleo Oboe, 4 relógios, `mRecLatencyTrimMs`, `.beatmap` v5 e motores/
  pesos de transcrição sem alteração (só caminhos novos do Estúdio, que o Palco não usa).

---

## FASE v7.3 — POLIMENTO PROFISSIONAL & LAYOUT ABA POR ABA (aberta em 08/12/2026)

**Regras da fase**
1. Uma aba por vez, sempre conferida nos prints reais do Galaxy S25 (em pé e deitado), nesta ordem:
   - [x] **1. Estúdio** (+ barra de navegação) — **aprovada no Galaxy S25 em 08/12/2026** (4ª entrega, PR #17, branch `claude/v7.3-estudio`).
   - [ ] 2. Palco
   - [ ] 3. Gravar
   - [ ] 4. Mixer
   - [ ] 5. Setlist
   - [ ] 6. Afinador
   - [ ] 7. Vídeo — **missão crítica antecipada:** sincronia áudio/vídeo do MP4 (branch `claude/v7.3-video-sync`, ver abaixo). O polimento de layout da aba continua na ordem.
   - [ ] 8. Perfil/Manual
2. **Sem Release oficial** até todas as abas estarem aprovadas nos prints: cada aba sai em branch/PR com o CI verde e o
   APK de teste nos *artifacts* do Actions. A `Release V7.3` só no fim.
3. **Zero regressão:** núcleo C++ Oboe, os 4 relógios, `.beatmap` v5 e motores/pesos de transcrição não mudam.

### Aba 1 — Estúdio (e barra de navegação)

#### Passo 1 — Estudo de caso
Padrões dos apps de referência, comparados com o uso real (palco e estudo no S25, em pé e deitado):

| App | O que fazem bem | O que adotamos |
|---|---|---|
| **Songsterr** | A TAB ocupa quase a tela toda; uma barra de transporte fina embaixo (play, velocidade, loop); o resto em menus | Partitura como protagonista; transporte de uma linha; ajustes em gavetas |
| **Guitar Pro (mobile)** | Barra de ferramentas mínima; mixer, afinação e faixas em painéis que abrem e fecham | Faixa, modo de visualização e editor em "TAB & Faixa"; mixer de stems num atalho |
| **Moises** | Player fixo embaixo com poucos controles; velocidade, tom e stems abrem *bottom sheets* uma de cada vez; o botão mostra o valor atual | 4 categorias com **uma gaveta por vez** e resumo no botão ("Tempo • 85%") |
| **forScore** | Tela cheia na partitura; as barras somem/encolhem e voltam com um toque | **Modo foco**: as 3 barras globais viram uma linha fina; tocar na partitura fecha a gaveta |

#### Diagnóstico nos prints do S25 (08/12, 12:05)
- **Bom:** alphaTab nítido (cifras F5/G5 acima da pauta, números de compasso verdes); Play grande; SYNTH|VS|MISTO claro; sincronia verde "123 compassos"; HUD legível.
- **Ruim:**
  1. **Partitura + TAB sufocadas.** Em pé sobravam menos de 150 dp de partitura: 3 barras globais (~174 dp), cabeçalho da música e painel de baixo de até 45% da altura. Deitado, a TAB saía cortada no rodapé (só a pontinha do "6"): a escala fixa 0,95 do alphaTab não cabia na altura que sobrava.
  2. **14 botões e cartões soltos empilhados.** Em pé era uma rolagem longa; deitado, a coluna da direita pedia 5 telas de rolagem.
  3. **Barra lateral cortada deitado.** Ela ficava abaixo das barras globais, e os 7 itens de texto não cabiam: Palco e Mixer saíam pelo topo.
  4. **Ícone "+" no lugar de Perfil em pé.** Sem nome no perfil, as iniciais caíam para "+".
  5. **Controles imprecisos.** "A/B desl." ficava sozinho em meia linha. O "Compasso −1" era o **deslocamento** da partitura em relação ao VS (a transcrição grava −1), mas parecia um contador de compasso.

#### Passo 2 — Plano (arquitetura visual da aba)
- **Modo foco:** no Estúdio, banda + IN/OUT/Tela + HUD viram **uma linha de 40 dp**, com IN/OUT reais, HUD, Perfil e a seta para abrir as barras completas (que mostram "Modo foco na partitura" para recolher). Em pé, o painel de controles tem no máximo **30% da altura**.
- **Transporte enxuto, sempre visível:** Play/Pause; tempo `3:20 / 4:03` com o compasso atual (`c. 87`) e a velocidade (`100%`, toque abre Tempo); chave deslizante `[SYNTH | VS | MISTO]`; chave única `[A · Stem | B · Synth]` no topo quando há stems (tocar no lado aceso desliga — fim do "A/B desl.").
- **4 categorias, uma gaveta por vez**, que fecha ao tocar na partitura. O botão acende com resumo quando algo está ligado:
  1. **Tempo & Loop:** velocidade 50/75/85/100% (chave deslizante), Loop A–B (+ início/fim), Count-in 1 comp., Speed Trainer (início → teto).
  2. **Afinação & Stems:** Tom −6…+6 (+ "Tom original") e atalho do Mixer de stems.
  3. **TAB & Faixa:** faixa exibida (folha de faixas/mixer do synth); modo **Part.+TAB | Partitura | TAB | Cifra**; editor rápido TAB + Desfazer.
  4. **Sincronia:** "Deslocamento da partitura (compassos)" (`−1 comp.`, com explicação), ajuste da música (ms), tela do aparelho (ms), Zerar.
- **Toque e animação (só Compose):** vibração curta + escala 0,96 em 100 ms nos botões principais; pílula deslizante de 150 ms nas chaves; gaveta abrindo em 160 ms com a seta girando 180°. Com "remover animações" do Android, tudo fica instantâneo. Nada lê o motor por quadro.
- **Navegação:** a barra lateral passa a ocupar a **altura inteira** (ao lado do cabeçalho), com ícone + nome e a altura dividida pelas 7 abas, sem rolagem. O botão Perfil em pé mostra o ícone de pessoa.

#### Passo 3 — Feito
| Problema | Correção | Onde |
|---|---|---|
| Partitura sufocada em pé | Modo foco (linha de 40 dp) + transporte e categorias em ~126 dp (gaveta aberta ≤ 30%) → partitura com **74% da altura livre no S25** (513 dp; antes ~150 dp com o painel no limite) | `StageFocusBar.kt`, `StageScoreScreen.kt`, `StageLayout` |
| TAB cortada deitado | Escala do alphaTab calculada da altura do visor (degraus de 0,05): S25 deitado 0,85 → sistema de 323 dp num visor de 348 dp | `StageLayout.alphaTabScale` |
| 14 botões soltos | Transporte + 4 categorias com gaveta única e resumo | `StudioControls.kt` |
| Barra lateral cortada | Altura inteira + ícones; S25 deitado = **53 dp por aba**, sem rolagem | `StageWindow.kt` (`StageNavRail`), `MainActivity.kt` |
| "+" no Perfil | Ícone de pessoa quando o perfil não tem nome nem foto | `MainActivity.kt` |
| "A/B desl." órfão | Chave única `[A · Stem | B · Synth]` | `StudioAbSwitch` |
| "Compasso −1" | Renomeado para **Deslocamento da partitura** (`−1 comp.` + explicação); compasso atual no transporte, nunca abaixo de `c. 1` | `StudioCategories` |
| Modo do visor | **Part.+TAB / Partitura / TAB / Cifra** (perfil de pauta do alphaTab; bateria fica sempre na pauta) | `buildAlphaTabSettings` |

Sem mudança no núcleo C++, nos relógios, no `.beatmap` v5 nem nos motores de transcrição: só a interface do Estúdio, o cabeçalho e a navegação.

#### Passo 4 — Testes
`StageLayoutTest` (novos):
- partitura ≥ 65% da altura livre em pé (360×800, 393×852 e 412×915) e painel ≤ 30%;
- escala deitado com partitura + TAB inteiras em todas as janelas de referência;
- 7 abas na barra lateral sem rolagem (≥ 48 dp no S25);
- resumo e "aceso" das 4 categorias;
- rótulos de deslocamento e de compasso sem `−1`;
- durações de animação respeitando o "remover animações".

CI: `testDebugUnitTest` + `assembleDebug` + `assembleRelease`, 0 avisos.

**Status (1ª entrega):** prints do S25 de 08/12 14:34 aprovaram o modo foco (linha de 40 dp, partitura ~74% em pé, escala inteira deitado), a barra lateral com as 7 abas e o ícone de Perfil. Pendências vistas nos prints: o botão "TAB • I…" cortado embaixo e o lápis ocupando o cabeçalho → 2ª entrega abaixo.

#### Aba 1 — 2ª entrega: Central de Faixas & Mixer, faders por instrumento, OLED e trabalho pesado em segundo plano

**Etapa 1 — Conferência no código (antes de mexer)**

| Área | Como estava | Consequência para o plano |
|---|---|---|
| alphaTab | Só desenha: `PlayerMode.EnabledExternalMedia`; o som do Estúdio é o **synth nativo** (TinySoundFont por canal MIDI) | `changeTrackVolume/Mute/Solo` do alphaTab não mudariam o som. O mixer do SYNTH usa o caminho real: `StudioScoreMeta` (Mute/Solo + **volume novo por faixa**) → `StudioMixer.channelGains` → `setChannelGains` (o C++ já aceita 0–2 por canal; **sem mudança no C++**) |
| `StemMix.h` | 6 stems, 0–150%, Mute/Solo atômicos, rampa de 10 ms, limiter −1 dBFS, caminho bit-exato com tudo a 100% | Os faders do modo VS mandam a mesma mistura de antes (`stemsSetMix`); nada novo no motor |
| Transcrição | Já em processo (`TranscriptionJobs` + `TranscriptionService` dataSync), com wake lock preso ao serviço | Generalizado para fila única de trabalho pesado; wake lock passou para o trabalho, devolvido no `finally` |
| Geração de stems | Presa ao `scope` da tela (`stemsJob`): trocar de aba cancelava | Foi para o gerenciador de processo (mesma fila e notificação da transcrição) |
| `FLAG_KEEP_SCREEN_ON` | O Estúdio ligava a flag durante a transcrição e os stems, e a `MainActivity` também mexia na mesma flag | Uma regra só (`OledRules.keepScreenOn`): processando com o player parado → flag solta |
| Exportação .gp/.mid | `scope.launch` da tela | Escopo do processo (`TranscriptionJobs.launchIo`); o projeto no disco já grava atômico (`.tmp` → nome final) |

**Etapa 1 — Pesquisa (prints Songsterr, Moises e Spotify de 08/12)**
- **Cabeçalho:** o Songsterr põe faixa, velocidade e loop num dock; o Moises, os instrumentos numa mesa de faders; o Spotify, o player numa pílula com estado. → O lápis sai do cabeçalho (vai para ⋮) e entra a **pílula Faixa & Áudio** (instrumento + faixa + LED/estado dos stems), que abre a Central. Ela também acaba com o "TAB • I…" cortado.
- **Knob × fader:** faders horizontais limpos, como os do Moises (trilha ciano, pegador redondo), são precisos no dedo e não brigam com a rolagem vertical. Knobs pequenos exigem gesto circular e erram no toque.
- **Trabalho preso à tela × gerenciador de processo:** só o de processo sobrevive a troca de aba, de app e a tela apagada. Ele usa o wake lock só durante o trabalho e roda **um trabalho pesado por vez**.

**Etapa 2 — Mantido × descartado**
- **Mantido sem mudança:** núcleo Oboe, os 4 relógios, `mRecLatencyTrimMs`, `.beatmap` v5, motores/pesos de transcrição, modo foco, barra lateral, ícone de Perfil, Count-in, Speed Trainer, Tom −6…+6, editor rápido TAB e chave A/B.
- **Descartado (registrado):**
  1. lápis solto no cabeçalho (virou "Editar partitura" no ⋮; editando, aparece "✓ Concluir");
  2. knobs giratórios pequenos;
  3. sliders todos abertos fora das gavetas;
  4. canais falsos no SYNTH (a Central lista só as faixas reais da partitura);
  5. APIs privadas do AOD da Samsung e wake lock depois do trabalho;
  6. duas tarefas pesadas ao mesmo tempo (transcrição + stems);
  7. `changeTrackVolume/Mute/Solo` do alphaTab, porque o player dele não toca no app (o synth é o nativo).

**Etapa 3 — Feito**

| Item | O que entrou | Onde |
|---|---|---|
| Pílula Faixa & Áudio | Instrumento + faixa exibida + LED (verde: stems ligados; ciano: prontos; âmbar: separando; cinza: sem stems) no lugar do lápis | `StudioAudioPill`, `StudioTopRow` |
| Central de Faixas & Mixer | Faixas com LED e barrinhas de atividade; Part.+TAB / Partitura / TAB / Cifra; editor rápido TAB com LED; **Separar Instrumentos (HD / Rápido)** com progresso; mixer por instrumento | `StudioCentral.kt` |
| Faders | Trilha ciano luminosa, pegador ●, %, **M** (LED vermelho), **S** (LED âmbar), trava magnética em 100% com vibração, toque duplo = 100%, envio a cada 40 ms no arrasto e salvamento ao soltar | `StageFader`, `MixerRow`, `FaderThrottle` |
| Mesas | VS: stems 0–150% (limiter −1 dBFS no motor); SYNTH: só faixas reais 0–100% + Synth geral + SoundFont; MISTO: chave `[Pistas Stems | Pistas Synth]` | `StudioCentralRules.boards` |
| Rodapé | 3 botões largos — **Tempo & Loop**, **Tom**, **Sincronia** — com ícone, LED e resumo na 2ª linha (sem corte) | `StudioCategoryButton` |
| Segundo plano | Fila única (`HeavyQueue`) para transcrição **e** stems, ForegroundService dataSync com `startForeground`/notify em `try`, `setProgress` + Cancelar, wake lock só durante o trabalho (`finally`) | `StudioTranscriptionService.kt` |
| Tela | Processando com o player parado → `FLAG_KEEP_SCREEN_ON` solta; **Modo OLED** (#000000, brilho 0,01, % grande, etapa, barra fina, muda de lugar a cada 45 s, toque duplo sai e devolve o brilho; automático opcional após 15 s sem toque; sai sozinho 30 s depois de concluir) | `StageOledMode.kt`, `MainActivity` |

**Etapa 4 — Testes:**
- `StudioCentralTest` (8): faders do synth só nas faixas reais e com Solo/Mute; volume por faixa salvo no meta (com compatibilidade de arquivo antigo); trava em 100% e teto de 150%; throttle de 40 ms; mesas por modo; fila única com o wake lock devolvido no sucesso, no erro e no cancelamento; textos da notificação; regras do OLED e da flag de tela.
- `StageLayoutTest`: 3 categorias sem corte.
- Testes nativos do `StemMix.h`: sem mudança, seguem no CI.

**Status (2ª entrega):** aprovada nos prints do S25 ("Central de Faixas & Mixer ficou show").

#### Aba 1 — 3ª entrega (fechamento): Timbres (.sf2) e revisão geral
- **Timbres (.sf2):** o botão simples ".sf2" da Central virou um botão de console **Timbres (.sf2)** (🎹, LED ciano, nome do banco ativo, vibração). Ele abre o **Banco de SoundFonts (.sf2)**, com três partes:
  - os **pacotes oficiais do GitHub** (Releases `soundfonts-v1`/`v2`: FluidR3 GM, GeneralUser GS, MuseScore General e FatBoy), religados ao mesmo downloader de antes da refatoração (progresso, SHA-256, ativação em 1 toque, Apagar, aviso de RAM no perfil Leve);
  - **Importar .sf2 do aparelho**;
  - **Restaurar Padrão (SONiVOX GM)**.
- **Revisão estática da aba — corrigido:**
  1. Mistura de stems salva com outro número de stems (ex.: separação Rápida de 4 e depois HD de 6) estourava o índice ao mexer no fader. Agora volta tudo a 100% (`StudioCentralRules.safeMix`).
  2. O fader guardava a largura da primeira composição: depois de girar a tela, o dedo e o pegador desalinhavam. Os gestos agora reiniciam quando a largura muda.
  3. O editor rápido TAB e a gaveta aberta passavam para a música seguinte. Agora valem por música.
  4. Em pé, com a chave A/B, o título quase sumia. A pílula encolhe para 132 dp e o título fica com ≥ 56 dp de 360 a 412 dp.
  5. Partitura sem faixas mostra um aviso na mesa do synth em vez de ficar vazia.
- **Revisão estática da aba — conferido sem mudança:**
  - sem música, sem `.beatmap` ou com partitura sem faixas: `trackOf`/`isPercussion`/`stringCount` protegidos, loop só com compassos, canais sem faixa ficam em 1;
  - sair do Estúdio: `resetToStage` + VS do Palco de volta. Mute/Solo/volume por faixa são da partitura e só soam no synth do Estúdio; os stems ficam fora do Palco;
  - wake lock devolvido no `finally` nos 3 caminhos (teste);
  - serviço para sozinho quando o trabalho termina;
  - Modo OLED devolve o brilho ao sair (o `onDispose` cobre toque duplo, Voltar e a saída automática 30 s depois de concluir) e a flag de tela segue a regra única.
- **Testes:** `StudioCentralTest.reviewEdgeCasesNeverCrash` (mistura com tamanho errado, partitura sem faixas, título na linha do topo).
- ~~**Aba 1 (Estúdio) — REVISADA.**~~ O APK desta entrega (run 48148008548) travou ao abrir o Estúdio no S25. A correção está na 4ª entrega, abaixo.

#### Aba 1 — 4ª entrega: correção do VerifyError, guarda do DEX no CI e auditoria funcional
- **Falha:** `java.lang.VerifyError: Verifier rejected class StageScoreScreenKt: void …StudioTab(...)`.
  - O `StudioTab` tinha cerca de 1.200 linhas num único método.
  - O `dexdump` mediu **272 registradores e 18.975 instruções** nele. Era o único método do app acima de 255 registradores. Os maiores que funcionam no S25 têm 241 e 244.
  - Os testes JVM não passam pelo verificador do ART, por isso o problema só apareceu no aparelho.
- **Correção (fatiamento):**
  - O `StudioTab` virou um despachante de cerca de 40 linhas.
  - O estado foi para `StudioSession`, que sobrevive à troca de música, e `StudioSongModel`, que é por música. As ações viraram funções comuns.
  - A tela foi dividida em composables pequenos, em arquivos próprios:
    - `StudioTabModel.kt`, `StudioTabEffects.kt`, `StudioScoreViewport.kt`;
    - `StudioTransportAndDrawers.kt`, `StudioTrackCentralSheet.kt`, `StudioTabDialogs.kt`.
  - As expressões `if/when` que estavam dentro de `Modifier` e parâmetros viraram `val` locais.
  - Com o strong skipping, a posição do VS (cerca de 60 Hz) recompõe só o relógio, a cifra e os efeitos. Antes recompunha o Estúdio inteiro.
  - Também foram fatiados o `StudioSoundFontPacks` (123 registradores) e removido o `StudioMixerSheet` (código morto, 169).
- **Resultado (run 48168949558, APK debug):**
  - O maior método do Estúdio agora é o `StudioSyncPanel`, com **118 registradores**, seguido do `SoundFontPackRow`, também com 118. O `StudioTab` ficou abaixo de 54.
  - O release R8 tem no máximo 31 registradores.
- **Guarda do DEX (obrigatória no CI):** `tools/ci/dex_guard.py`, executado depois de `assembleDebug`/`assembleRelease`.
  - O `dexdump` confere a estrutura de todos os `classes*.dex` e mede `registers_size`/`insns_size` de cada método `com.stagereaper.console.*`.
  - **Limites:**
    - 120 registradores / 3.500 instruções para todo método novo ou não listado;
    - teto absoluto de **250 registradores** para qualquer método.
  - A dívida antiga de outras abas está congelada em `tools/ci/dex_baseline.txt`, com 32 métodos medidos. É uma catraca: nenhum pode crescer, e cada aba zera os seus na própria fase.
  - O step roda com `pipefail`: qualquer violação ou falha do `dexdump` derruba o build.
- **Auditoria funcional — corrigido:**
  1. VerifyError do `StudioTab` (fatiamento + guarda no CI).
  2. O editor rápido da TAB ficava aberto ou com referência velha depois de importar, remover a partitura, trocar de pista, entrar na edição ou desligar o modo. Agora ele é limpo em todos esses casos. O host também escrevia estado no meio da composição; agora usa `LaunchedEffect`.
  3. Desfazer/Refazer perdia um passo da pilha quando a partitura ainda não estava pronta e podia correr junto com uma edição. Agora há trava por `editBusy`, o passo é devolvido à pilha, e uma falha avisa o usuário.
  4. Remover a partitura deixava a seleção de batida antiga. Agora ela é limpa.
  5. A barra de progresso do Banco de SoundFonts podia virar NaN/∞ com servidor sem `Content-Length`. Agora é limitada a 0…1.
  6. O teste `isFile` do VS rodava a cada quadro, duas vezes. Agora é lembrado pelo caminho do arquivo.
- **Auditoria funcional — conferido sem mudança:**
  - faders: stems 0–150 % e pistas 0–100 % com ímã em 100 % e toque duplo que volta a 100 %; synth mestre 0–150 %; M/S; mistura salva com outro número de stems (`safeMix`); Central isolada do Palco;
  - Banco de SoundFonts: download com retomada e SHA-256, falha offline com mensagem, importação local e restauração SONiVOX;
  - estudo: Play/Pause, Count-in, Speed Trainer, Loop A–B, Tom ±6, Undo/Redo, modos do visor e deslocamentos de sincronia;
  - segundo plano: fila única, ForegroundService dataSync e wake lock devolvido no `finally`.
- **Testes:**
  - `StudioCentralTest`: a chave A/B roteia só stem ou só synth em todos os modos; o progresso nunca é NaN.
  - `StageLayoutTest.studioTabStaysAThinDispatcher`: o corpo do `StudioTab` tem no máximo 70 linhas e nenhuma lambda `@Composable` inline.
  - Os testes nativos continuam iguais, já que o núcleo C++ não mudou, e passaram no CI.
- **Sem Release.** O APK de teste é o artifact `StageReaper-S25-APK` do run 48168949558. Próximo passo: prints do S25 para aprovar a Aba 1.

### Missão crítica — sincronia Áudio/Vídeo do MP4 (aba Vídeo, aberta em 08/12/2026)
**Sintoma (S25):** em todas as configurações — mic interno e Joyo MOMIX CAB (USB-C, 48 kHz), 30 e 60 fps — o som do MP4 vem antes da imagem.

#### Etapa 1 — Relatório de diagnóstico do pipeline antes desta entrega
Caminho: Camera2 → superfície do encoder H.264/HEVC → `MediaMuxer`. O PCM sai do anel de gravação do motor Oboe (entrada + VS + Click + Count-in, como no WAV) → `MediaCodec` AAC → o mesmo `MediaMuxer`. Código em `StageVideoEngine.kt` (`StageVideoController`).
1. **Domínio de relógio.**
   - Vídeo: PTS = timestamp do sensor (início da exposição). O código usava só `SENSOR_INFO_TIMESTAMP_SOURCE`: REALTIME virava a ponte `elapsedRealtimeNanos − nanoTime`, e qualquer outro valor era tratado como MONOTONIC. Uma câmera que declara UNKNOWN mas carimba em BOOTTIME (comum) fica deslocada por todo o tempo de sono do aparelho (horas). O 1º quadro caía fora da janela de ±3 s e o código ia para o **modo estimado**.
   - Áudio: o instante da amostra 0 vinha de `AudioStream::getTimestamp(CLOCK_MONOTONIC)` (ADC da entrada ou DAC da saída) via `getRecordingStartTimeNanos()`. Sem nenhuma checagem de sanidade: um timestamp em outra base de posição (contador reiniciado, overrun no início) entrava direto.
2. **Alinhamento do t = 0.**
   - O áudio era cortado pelo 1º quadro **codificado**, mas o muxer só iniciava quando o formato do AAC aparecia. Os quadros anteriores eram **jogados fora**, inclusive o IDR inicial (com quadro-chave a cada 1 s, o 1º segundo do vídeo podia nem decodificar).
   - Áudio e vídeo começavam em instantes diferentes, e a sincronia dependia da *edit list* do MP4, que muitos players e apps de redes sociais ignoram.
   - No modo estimado, o áudio começava no **instante da decisão**: depois de o quadro sair do encoder mais até 700 ms de espera. Ou seja, áudio **adiantado** pela latência da câmera e do encoder, sempre no mesmo sentido do sintoma.
3. **Latência de hardware.**
   - Áudio: o ADC/DAC só era tratado via timestamp do Oboe, sem plano B medido.
   - Câmera: o timestamp é o início da exposição, e o movimento aparece no meio do quadro (exposição/2 + rolling shutter/2, ~10–25 ms). Isso não era tratado, nem em 30 nem em 60 fps.
4. **Deriva.**
   - O PTS do áudio era só a contagem de amostras (`amostras / taxa`), sem seguir o relógio do hardware. Uma interface USB com cristal próprio a 100 ppm desloca ~60 ms a cada 10 min.
   - Amostras perdidas também eram ignoradas: o encoder travado descartava o resto do bloco e o anel cheio perdia amostras. O áudio ia ficando **adiantado**.
   - Achado extra: com "Entrada" ligada mas sem stream de entrada ativo, o AAC usava a taxa da entrada para amostras geradas na taxa da saída.

#### Etapa 2 — Descartes (registrados)
- **Descartado:** atrasar a saída de fone/monitoramento ao vivo do Oboe. Toda compensação vale só para o arquivo MP4.
- **Descartado:** alterar `mRecLatencyTrimMs` ou o motor de gravação WAV da aba Gravar. O C++ ganhou só consultas somente leitura e um contador de amostras perdidas.
- **Descartado:** zerar o PTS de áudio e de vídeo de forma independente no 1º buffer de cada trilha (deslocamento sistemático).
- **Descartado:** enviar ao `MediaMuxer` PTS negativo, duplicado ou fora de ordem (crash nativo no `MPEG4Writer`).

#### Etapa 3 — Implementação (branch `claude/v7.3-video-sync`)
- **Um relógio só (CLOCK_MONOTONIC, em ns)** — `StageAvSync.kt`:
  - `AvClock.detectCameraBase` decide BOOTTIME ou MONOTONIC pela proximidade do 1º quadro com os dois relógios, como o CameraX faz. A fonte declarada só desempata.
  - A ponte `elapsedRealtimeNanos − nanoTime` é medida no instante da chegada do quadro.
- **Início do vídeo** (`AvAligner.pickVideoStart`):
  - sensor → MONOTONIC, deslocado para o **centro do quadro** (`SENSOR_EXPOSURE_TIME`/2 + `SENSOR_ROLLING_SHUTTER_SKEW`/2 do `TotalCaptureResult` do próprio quadro);
  - um PTS sem relação com os relógios cai numa estimativa marcada como não confiável.
- **Início do áudio** (`AvAligner.pickAudioStart`):
  - usa o timestamp do Oboe só quando ele cabe na janela física medida pela chegada: entrada, ADC até 300 ms antes; saída, DAC até 600 ms depois;
  - fora disso, chegada ∓ latência medida pelo Oboe.
- **t = 0 no 1º quadro real** (IDR):
  - quadros e AAC que saem antes do muxer iniciar ficam numa fila e são escritos assim que ele inicia, até 64 MB;
  - as duas trilhas começam juntas em 0, sem depender da edit list;
  - o áudio anterior ao 1º quadro é descartado amostra a amostra (`AvAudioFeeder`).
- **Linha de atraso** (`PcmDelayLine`, anel pré-carregado com silêncio):
  - quando o áudio começou depois do vídeo, ou com ajuste positivo, o som entra atrasado no MP4;
  - nunca é adiantado de forma artificial e nunca passa pelo monitor ao vivo.
- **Deriva** (`AvDriftCorrector`, `AvAudioFeeder.onClock`):
  - a cada ~100 ms compara a contagem de amostras com o instante do quadro pelo timestamp do Oboe (`getRecordingFrameTimeNanos`, novo, somente leitura);
  - fora da zona morta de 2 ms insere ou remove 1 quadro por vez (inaudível);
  - um salto sustentado (amostras perdidas no anel, contadas por `getRecordingDroppedSamples`) é corrigido de uma vez;
  - o encoder travado não descarta mais em silêncio: o PTS avança.
- **Ajuste fino "Sincronia Áudio/Vídeo (ms)"** — pílula no submenu de áudio da aba Vídeo (`VideoAvSyncPanel.kt`):
  - −250 a +250 ms, passo de 1 ms, botões −5/−1/+1/+5 e **Padrão**;
  - salvo separado por **Mic interno × Interface USB** e por **30 × 60 fps** (`AvSyncPrefs`);
  - aplicado só no MP4, na próxima gravação; positivo = atrasa o som;
  - o padrão pré-calibrado é 0 ms sobre a compensação automática; a tabela `AvSyncPrefs.defaults` recebe a calibração de campo;
  - o painel mostra o diagnóstico da última gravação: base da câmera, fonte do áudio, desvio inicial e ajuste.
- **`MediaMuxer` blindado:**
  - `MonotonicPts` garante `pts > último` por trilha;
  - o arquivo só é publicado se o muxer iniciou, recebeu vídeo e fechou sem erro (gravação < 1 s ou falha = descartado, nunca um MP4 quebrado na Galeria);
  - `stop`/`release` dos codecs são separados.
- **Taxa do AAC** = taxa de quem conduz a gravação (entrada só se estiver ativa).
- **Zero regressão:**
  - os 4 relógios do Palco, `mRecLatencyTrimMs`, a gravação WAV, o `.beatmap v5` e os arquivos da Aba 1 não mudaram;
  - o `VideoTabScreen` só ganhou uma chamada (a dívida congelada do dexdump não cresce).

#### Etapa 4 — Testes
- **JVM** — `StageAvSyncTest`:
  - detecção e conversão BOOTTIME/MONOTONIC;
  - sanidade dos inícios de vídeo e áudio;
  - descarte do áudio anterior ao 1º quadro, atraso, sinal do ajuste e teto;
  - quadros estéreo inteiros, linha de atraso em anel;
  - deriva de 150 ppm por 10 min com jitter, salto de amostras perdidas;
  - PTS estritamente crescente;
  - chave salva por entrada × FPS.
- **Nativo** — `avclock_test.cpp`: quadro → instante e deriva de 100 ppm.
- `dexdump` obrigatório no CI.


### Pacote v7.3 — Estúdio (voz, pistas) + pesca geral de áudio/vídeo (10/12/2026, branch `claude/v7.3-estudio-voz`)
Duas fases com checkpoint: a Fase 1 foi salva e ficou verde no CI (run 48547545690) antes da Fase 2.
Bancada: `tools/transcribe-lab/v73` — mesma cadeia do app. Stems do HTDemucs HD das músicas inteiras, C++ do app via
`ctypes`, PESTO e RMVPE no ONNX Runtime. Áudios e gabaritos ficam fora do Git.

#### Fase 1 — antes × depois (gabaritos reais)
- **Kiss:** voz do VS (stem `vocals`) × melodia do karaokê (canal 6, 191 notas, deslocamento de −3,5 semínimas achado pelo f0 cru, neutro entre variantes).
- **Spring:** melodia (stem `Outros`, o caminho do app para música instrumental) × sax do `.mid` (canal 2, 274 notas, −3 semínimas).
- **Métricas:**
  - nota = ataque ±100 ms e altura exata;
  - RPA = quadros de 10 ms do gabarito com a altura certa (±½ semitom).

| Variante | Kiss F1 (P / R) | Kiss RPA | Spring F1 | Decisão |
|---|---|---|---|---|
| PESTO atual (linha de base; igual ao S25: 232 × 233 notas) | 0,118 (0,108 / 0,131) | 0,210 | 0,338 | — |
| + passa-banda 85–1.100 Hz | 0,124 | 0,240 | 0,330 | só na voz isolada |
| + anti-oitava (< 180 ms, ±12 st) | 0,122 | 0,233 | 0,338 | **entrou** |
| **PESTO calibrado** = passa-banda + anti-oitava (C++ do app) | **0,129** (0,116 / 0,147) | **0,254** | 0,322 → por isso **só no stem de voz** | **entrou** |
| + gate de confiança 0,72 | 0,110 | 0,187 | 0,249 | descartado |
| + gate de energia −36 dBFS | 0,118 | 0,210 | 0,338 | descartado (sem efeito) |
| + fusão de vibrato (90 ms) | 0,118 | 0,210 | 0,338 | descartado (sem efeito) |
| Pedido completo (passa-banda + 0,72 + −36 dBFS + anti-oitava + vibrato) | 0,132 | 0,205 | **0,180** (corta metade das notas reais) | descartado |
| **RMVPE Pro** FP32 / **FP16** (limiar 0,2) | 0,137 / **0,138** | 0,280 / 0,279 | 0,207 / 0,208 | **entrou, só no stem de voz** |

- **RMVPE Pro** (`models-v7`, workflow `studio-models-v7.yml`):
  - FP32 do Release de teste convertido para FP16, com GRU em float32 (o CPU do ORT não tem GRU FP16);
  - entradas e saídas em float32, 180.920.537 bytes;
  - paridade FP16 × FP32: 0,09 cent no máximo no sinal sintético, e o mesmo F1 no Kiss real.
- **Cadeia RMVPE no app** (`RmvpeVocalExtractor`):
  - mel 128 HTK e decodificação de 9 bins em C++ (`rmvpeMel`/`rmvpeDecode`), iguais ao Python (mel: erro 2e-4; f0: 0,00 cent);
  - blocos de 14,72 s com 0,48 s de contexto (1.568 = 49 × 32 quadros).
- **2 Guitarras: Base + Solo — descartado.**
  - Gabarito: karaokê Solo = canais 7 + 14 (329 + 34 notas), Base = 2 + 13 + 4.
  - Das 1.723 notas de guitarra do MuScriptor medium, 1.016 casam com o gabarito, mas só 71 são do solo.
  - Corte por altura: ≥ 62 → Solo F1 0,268 (P 0,211); ≥ 59 → 0,311 (P 0,230); ≥ 65 → 0,276 (P 0,270). Ou seja, 73–79% da "Guitarra Solo" seria a base.
  - Voz de cima + trecho de solo: ≤ 3% de notas → cairia sempre na regra dos < 6% (pista única).
  - "1 Guitarra (Padrão)" segue 100% igual.
- **Expressão do Solo (bends/vibrato por YIN) — descartado.**
  - O karaokê tem 17 notas com pitch bend ≥ ½ semitom, quase todas acordes com alavanca em 158–165 s.
  - O YIN no stem de guitarra, sobre as notas ≥ 59 monofônicas ≥ 150 ms do MuScriptor, achou 0 bends e 0 vibratos: recall 0/17, mesmo com confiança 0,5.
  - Mesmo resultado do PESTO na v6.7: a guitarra fica limpa.
- **+ Nova Pista — entrou** (recurso manual, sem bancada):
  - Central de Faixas & Mixer → "+ Nova Pista" → Guitarra Solo (GM 30) / Guitarra Base (29) / Violão (25) / Baixo (33) / Teclado/Synth (81) / Bateria;
  - pausas na fórmula de cada compasso (32 × 4/4 se a partitura não tiver compassos);
  - salva no `.gp` com Desfazer e abre o editor de TAB na 1ª batida;
  - as pistas manuais têm 🗑 com confirmação, e fica ao menos 1 pista;
  - `meta.json` guarda `manualTracks` e o mixer é reindexado ao excluir.
- **Texto:** "(deslocamento -1)" → "(ajuste de compasso -1)" no resumo da transcrição.
- **dexdump:**
  - composables novos em arquivos próprios (`StudioVoicePacks`, `StudioCentralTracks`);
  - o passo de voz saiu do `StudioTranscriber.run`, que caiu de 19.636 para 19.554 instruções;
  - os diálogos congelados (Transcrever, Central) encolheram.
- **Testes:** `voice73_test.cpp` (anti-oitava, passa-banda, mel/decodificação) e `StudioVoiceTracksTest` (blocos do RMVPE, calibragem só na voz, pista nova com ida e volta no `.gp`, mixer reindexado).

#### Fase 2 — pesca geral (áudio + vídeo + sincronia)
| # | Área | Encontrado | Correção |
|---|---|---|---|
| 1 | MP4 × USB | Ao plugar ou desplugar a interface no meio da gravação, o motor reabre os streams e o contador de quadros recomeça. A correção de deriva do MP4 (PR #18) via um salto de segundos e inseria ou removia esse tanto de áudio. | `AvDriftCorrector` reancora quando o salto passa de 500 ms, sem mexer no áudio. Deriva (< 2 ms) e amostra perdida (40–500 ms) seguem como antes. Teste: `streamRestartIsRebasedNotCorrected`. |
| 2 | MP4 (vídeo) | O encoder não proibia quadros B. Com B-frames (padrão de alguns HEVC), a saída vem com PTS fora de ordem e a guarda de PTS crescente reescreveria os tempos. | `KEY_MAX_B_FRAMES = 0` |
| 3 | WAV (Gravar) | Corte do início e do fim num valor qualquer da onda (ou num degrau de DC da interface) = clique. | Rampa de 5 ms no início e no fim (`PcmEdgeFader`), só no arquivo. Teste em `WavFilesTest`. |
| 4 | WAV (Gravar) | Saída por cancelamento (tela/aba encerrada antes do Stop) deixava no anel o áudio ainda não drenado. | O `finally` drena o anel (máx. 256 blocos) antes de fechar o cabeçalho. |
| 5 | Vídeo (UI) | A pílula dizia sempre "Latência USB", mesmo com o microfone do aparelho. | "Latência Mic: XX ms" com o microfone e "Latência USB: XX ms" só com interface USB, atualizada ao plugar (`AudioDeviceCallback`). O painel de Sincronia A/V segue a mesma entrada viva. |

**Conferido sem precisar de mudança:**
- **Callback do Oboe:** `onAudioReady` → `renderOutputFrames`/`processInputFrames` e tudo o que chamam (`StudioRuntime`, `StemBus`, detector de batida, anel de gravação/monitor) sem lock, alocação, log ou JNI. As travas do `StemBus` e do analisador de batida ficam só nas threads de controle.
- **Hot-plug:** `onErrorAfterClose(ErrorDisconnected)` reabre saída e entrada sob `mStreamLock` e realinha o clique; os streams anteriores são fechados antes. A taxa de 48 kHz é pedida no builder, e o Oboe/AAudio converte quando o aparelho usa 44,1 kHz.
- **WAV:** cabeçalho canônico de 44 bytes, divisão em partes de 2 GB sem partir quadros, cabeçalho fechado no `finally` e reparo automático na próxima abertura (A2).
- **Sincronia de todas as fontes no MP4:** Entrada, VS, Click e Count-in saem do mesmo anel de gravação do motor (mesmo índice de quadro), então todas usam o mesmo início (`firstVideo` × ADC/DAC) e a mesma correção de deriva. Não há caminho separado que possa adiantar uma delas.
- **Câmera:**
  - dica de orientação pela fórmula do Android (frontal: sensor + aparelho; traseira: sensor − aparelho);
  - 30/60 fps pelo mesmo caminho (o ajuste fino é salvo por FPS);
  - gravação < 1 s descartada (PR #18);
  - tela acesa durante a gravação (`OledRules.keepScreenOn`).

**Limite:** é auditoria de código + CI. Hot-plug real da Joyo, troca rápida de abas e carga térmica precisam do checklist no S25.

#### Correção — fechamento ao abrir a partitura pós-transcrição (S25, 10/12/2026, PR #19)
- **Registro:**
  - `java.lang.NullPointerException` em `alphaTab.AlphaTabApiBase.internalCursorUpdateBeat`;
  - origem: tarefa `cursorUpdateBeat` postada pelo `AndroidUiFacade.beginInvoke` (`Handler.post`).
- **Causa raiz** (código do alphaTab 1.6.3, `AlphaTabApiBase.ts`):
  1. Cada posição nova enfileira no Handler da UI uma tarefa que, no cursor animado, lê `this._currentBeat!.start`.
  2. O `onPostRenderFinished` (fim de cada renderização, postado pelo renderizador em thread própria) faz `_currentBeat = null` e tenta recalcular.
  3. Logo depois de abrir uma partitura nova, trocar de pista, `+ Nova Pista` ou Desfazer, o recálculo falha (tabela de ticks/limites ainda não prontos) e `_currentBeat` fica nulo.
  4. As tarefas de cursor que já estavam na fila rodam em seguida → NPE.
  - O Estúdio alimenta o cursor a cada quadro de tela (~120 Hz), então sempre há tarefa na fila nesse instante.
- **Blindagem** (`StudioScoreGate.kt`):
  - `ScoreRenderGate` (máquina de estados pura, testada) + `AlphaTabGuard` (ponte Android, fora do composable).
  - Antes de qualquer carga — partitura, pista, `+ Nova Pista`, Desfazer, configuração/orientação — `api.pause()`, `isScoreReady = false` e geração +1.
  - `renderStarted` (inclusive redimensionamento que o app não pede) conta a renderização em voo.
  - O `postRenderFinished` da última renderização libera `isScoreReady`. A tarefa de liberação é postada no FIM da mesma fila; só ao rodar religa o cursor animado, e só se a geração não mudou.
  - Até lá, as tarefas antigas rodam com o cursor animado desligado: o único ramo do alphaTab que lê `_currentBeat!!` fica fora do caminho.
  - Enquanto não está pronta (ou depois de destruída): nada de posição para o cursor (`updatePosition`), `play()`, sync points nem velocidade. Uma geração "pronta" reaplica Play/sync/velocidade.
  - Desmontagem: `api.pause()` + `isDestroyed = true` antes do destroy que a `AlphaTabView` faz ao sair da janela.
  - Rede de segurança: renderização que nunca avisa o fim libera em 10 s; carga que falha antes de renderizar libera na hora.
- **Testes:** `ScoreRenderGateTest`, com a fila do Handler simulada:
  - reprodução do bug sem a trava;
  - bloqueio até o `renderFinished` e o esvaziamento da fila;
  - tarefa antiga durante a re-renderização;
  - troca rápida de pista / `+ Nova Pista` com renderizações encavaladas e ficha velha;
  - descarte depois do destroy;
  - rede de segurança.
- **Intocados:** motores ONNX, núcleo Oboe, `.beatmap v5`, sincronia A/V e as correções de áudio/vídeo do PR #19.

---

## FASE v7.4 — TRANSCRIÇÃO CALIBRADA (aberta em 12/12/2026, PR #20)

**Ponto de restauração:** PRs #17, #18 e #19 mesclados na `main` e Release **V7.3** (versionCode 703, o "v7.3.0") com o
APK estável — Vídeo/Áudio sincronizados, USB hot-plug, RMVPE Pro e alphaTab blindado. A v7.4 roda na branch
`claude/v7.4-transcricao-calibrada`, sem Release (só o artefato `StageReaper-S25-APK`).

### Bancada (`tools/transcribe-lab/v74`, arquivos protegidos só no ambiente local)
- **Nothing Ever Dies (Kamelot)** × `.mid` gerado no site do MuScriptor (mix inteira). O `.mid` do site começa 1,24 s
  depois do MP3 (atraso do codificador) — alinhado antes de medir.
- **Descoberta principal:** o app já roda o MuScriptor no VS completo, e a decodificação dele bate com o site
  (guitarra F1 0,816, baixo 0,946, bateria 0,901, mesmos programas GM: 29/33/48/52/128). A "riqueza" perdida estava
  DEPOIS do modelo:
  1. **pistas descartadas** — Cordas (programa 48) caíam fora por não haver pista "Teclado/Outros" escolhida;
  2. **escrita da partitura** — o escritor cortava toda nota no ataque seguinte da mesma pista: das notas longas da
     guitarra (≥ 0,8 s) só 23% saíam inteiras na partitura, contra 64% na decodificação.
- **Corte "na fronteira de 5 s":** não existe a mais na decodificação. O app força o prólogo de "tie" entre blocos;
  21 notas terminam a ≤ 10 ms de uma fronteira contra 23 esperadas ao acaso. As "emendas" contadas na fronteira
  (41) são re-ataques reais da palhetada (o `.mid` do site tem ~37 nas mesmas posições).

| Música (referência) | Família | Cru (v7.3) F1 / F1 com fim / longas inteiras | Calibrado v7.4 |
|---|---|---|---|
| Nothing Ever Dies (`.mid` do site) | Guitarra | 0,816 / 0,664 / 0,23 | 0,816 / **0,690** / **0,61** |
| | Baixo | 0,946 / 0,865 / 0,56 | 0,946 / 0,865 / 0,56 |
| | Cordas | — (descartadas) | **0,860** / 0,661 |
| | Bateria (MuScriptor) | 0,901 | 0,901 |
| Creatures of the Night (karaokê) | Guitarra | 0,497 / 0,453 / 0,12 | 0,497 / 0,455 / 0,12 |
| | Baixo | 0,550 / 0,445 | 0,550 / 0,445 |
| Spring Yard Zone (MIDI do jogo) | Baixo | 0,780 / 0,270 | 0,780 / 0,270 |

Ataque a ±50 ms com a altura exata; "com fim" = fim a ±max(50 ms, 20%); "longas" = notas de referência ≥ 0,8 s
saindo inteiras. Kiss e Spring: só 3 programas no MuScriptor (29/33/128) — as pistas GM não mudam nada ali (sem regressão).

**Filtros medidos um a um** (NED; Kiss/Spring de controle):

| Filtro | Resultado | Calibrado |
|---|---|---|
| a) Pistas por programa GM (piso 40 notas / 4 s) | Cordas 0 → 0,860; Synth Lead fantasma (37 notas, ausente no site) fica fora pelo piso | **Liga** |
| f) Voz 2 (pautas) / Let Ring (TAB) | longas da guitarra 0,23 → 0,61; F1 com fim 0,664 → 0,690 | **Liga** |
| Costura de 5 s no decodificador | 0,816 → 0,814 (junta re-ataques reais) | Desliga |
| b) Harmônicos +12/+19 | 0,816 → 0,810 | Desliga |
| c) Refratária 35 ms na bateria | 0 golpes alterados (o detector do ADTOF já tem 50 ms por peça) | Desliga |
| d) Onset snapping ±40 ms | NED +0,003; Kiss: notas longas 0,12 → 0,10 | Desliga |
| e) Lacunas < 85 ms + RMS | 0,816 → 0,720 (o MuScriptor escreve re-ataque com lacuna 0; mix sem energia por nota) | Desliga |
| g) Bends/vibrato pela f0 | voz: 53 bends e 40 vibratos, mas o `.mid` não escreve bend (F1 0,301 → 0,293); guitarra: 3 de 6 marcações em acorde | Desliga (só voz, Personalizado) |
| h) Base × Solo | Solo 21–27% de acerto (v7.3); o `.mid` do site também tem 1 guitarra só | Desliga (experimental) |

**Outros números da bancada:**
- Voz do NED: o MuScriptor ouviu a voz (F1 0,682). O RMVPE Pro no stem de voz ficou em 0,301 nesta música — por isso a
  voz continua seguindo a regra da v6.5 (MuScriptor quando ele ouve voz).
- ADTOF: stem de bateria 0,827 × mix completa 0,800. O `Source.MIX` já lê a mix; nos stems ele continua no stem.

### Arquitetura entregue
- **Cache bruto** (`StudioTxRaw.kt`, `tx_raw.bin` na pasta da música). Guarda:
  - os tokens de cada bloco de 5 s do MuScriptor;
  - as pistas que ficaram com ele e as notas movidas pelo portão guitarra × teclado;
  - o re-scan de solo;
  - as notas do ADTOF/RMVPE/PESTO/Transkun/Basic Pitch;
  - a grade final, a cifra, a curva f0 da voz (cents, 10 ms), os ataques e o RMS do VS.

  Chave: SHA-256 do PCM do VS + `.beatmap` + pedido + versão (sha) dos modelos. Mudou algo = "cache desatualizado".
- **Linha de montagem** (`StudioCalibPipeline.kt`, pura): decodificação (costura opcional no próprio `MuTracker`) →
  a → b → c → d → e → f → g → h → i (quantização/exportação no `TxScoreBuilder`, na grade do cache — os sync points
  nunca são recalculados pelas notas). Perfil **Cru** = saída idêntica à v7.3.
- **Regeneração** (`StudioTxRegen.kt` + `StudioCalibController.kt`): trocar perfil/chave refaz só o pós-processamento
  (< 50 ms, testado na JVM) e grava o `.gp`. Nenhuma rede neural roda de novo.
- **Painel** (`StudioCalibrationSheet.kt`, menu ⋯ → "Calibrar transcrição"):
  - 3 perfis: Cru (IA Pura) / Calibrado (Recomendado) / Personalizado;
  - 9 chaves com título e o que fazem na partitura;
  - o status do cache.
- **Escritor** (`StudioImport.kt`): Voz 2, Let Ring, bend (pontos 0–60 em quartos de tom) e vibrato. `toScore`
  fatiado em `segmentsOf`/`writeBar`/`applyExpr`. Ida e volta pelo `.gp` testada.
- **Filtros** (`StudioCalibFilters.kt`, `StudioGmTracks.kt`): um objeto puro por filtro, sem `when` gigante.
- **Testes JVM** (`StudioCalibTest`):
  - costura (reataque do tie, desliga/religa, fim antes da fronteira, fora da janela, cauda);
  - cada filtro;
  - pistas GM com piso;
  - cache (ida e volta e < 50 ms);
  - Cru = v7.3;
  - partitura com Voz 2/Let Ring/bend/vibrato pelo `.gp`.
- **dex:** a passada do MuScriptor e a montagem das pistas (Transkun/Basic Pitch/ADTOF) saíram do `run` da transcrição.

### alphaTab 1.6.3 → 1.8.4
- A 1.8 corrigiu na origem a corrida do cursor: a tarefa enfileirada leva o próprio resultado da busca, sem
  `_currentBeat!!`, e `onPostRenderFinished` sai cedo com a API destruída.
- O `ScoreRenderGate` fica como segunda barreira (testes mantidos).
- A **1.9.0** (mais nova) foi compilada com Kotlin 2.4/AGP 9.5; o app está em Kotlin 2.1.21/AGP 8.9.1. Ela fica para uma
  migração de toolchain à parte: a 1.8.4 é a última estável que o compilador atual lê.
- A 1.8.4 traz o `androidx.core` 1.17, que exige compileSdk 36. O alphaTab só usa `androidx.core.view.children`
  (API antiga), então o core ficou travado na 1.16.0 — a mesma que a 1.6.3 trazia.

### Varredura de áudio e vídeo (antes da v7.4)
1. **Cabine (Palco → tocar take):** `RecordingTimelinePlayer` montava o `MediaPlayer` dentro de um `apply`.
   - Problema 1: take apagado ou corrompido deixava o player meio construído preso no processo (um por toque).
   - Problema 2: `stop()` em estado de erro pulava o `release()`.
   - Correção: o player só vira campo depois de preparado; `stop` e `release` ficam separados.
2. **Galeria de vídeo:** `setDataSource` de um vídeo apagado ou sem permissão lançava `IOException` dentro da
   composição e fechava a aba. Agora o player só fica parado, com `OnErrorListener`. A preparação saiu do
   `@Composable` (dex).
3. **WAV separado da gravação de vídeo:**
   - Problema 1: o cabeçalho próprio estourava o `Int` acima de 2/4 GB.
   - Problema 2: depois de um erro de disco cada bloco tentava de novo, e o arquivo ficava com mais bytes que o cabeçalho.
   - Correção: usa o cabeçalho da cabine (`WavFiles`), para no teto de 2 GB (~3 h) e no 1º erro de disco. O MP4 segue.
4. **Observações sem mudança (registradas):**
   - `VideoRecorderManager.kt` é código morto (nenhuma referência).
   - O serviço em primeiro plano declara `camera` no manifesto, mas não o pede no `startForeground`: gravar vídeo com a
     tela bloqueada depende do aparelho. Mudar isso altera o comportamento da câmera em segundo plano, então ficou
     para decisão.
   - Wake lock de 6 h no `StageAudioService`.

**Intocados:** núcleo Oboe, sincronia A/V, hot-plug USB, arquivos `.onnx`, `.beatmap v5`.

### v7.4 — 2ª rodada: auditoria de sincronia + correções do S25 (12/12/2026)
Dados do S25: 3 execuções reais (Kiss, Nothing Ever Dies, Spring Yard Zone), perfil Calibrado, pack de 6 stems.

#### Auditoria de ponta a ponta (bancada `tools/transcribe-lab/v74/`: `skew74.py`, `phys74.py`, `grid_ned.py`, `lat74.py`)
- **Origem t=0:**
  - VS e transcrição usam o mesmo PCM (`decodeUriToStereo48k`): silêncio e encoder delay do MP3 entram iguais nos dois.
  - O "ajuste de compasso −1" e o deslocamento do Tempo 1 só mexem na grade; os sync points são escritos **por
    compasso** pelo frame real da grade. Por isso a deriva não acumula entre compassos.
- **Relógio entre motores** (atraso medido contra o fluxo espectral de alta resolução, início/meio/fim, NED/Kiss/Spring):

  | Motor | atraso | deriva |
  |---|---|---|
  | MuScriptor | +26 / +30 / +18 ms | nenhuma |
  | ADTOF | +11 / +4 / −2 ms | nenhuma |
  | Beat This! | +18–22 ms | nenhuma |
  | detector de ataque do app | +2–10 ms | nenhuma |

  - As contagens de amostras e reamostragens (44,1/48/16/22,05 kHz; sinc polifásico de fase zero) não derivam.
  - Compensado: MuScriptor −20 ms (`MU_LATENCY_SEC`) e Beat This! −10 ms.
- **Causa da "dessincronia" do NED:**
  - O `.beatmap` estava fixo em 142,9 BPM, mas o clique real é constante em 146,0 BPM. Isso dava ~15 tempos de deriva
    no fim.
  - O Beat This! acertava, mas foi rejeitado como "instável" (cv 0,18), porque entre 135 e 225 s a rede marca o pulso
    3:2 (214 BPM).
  - Correção: `StudioBeatRefine` refaz a troca de nível no pulso dominante, com fase contínua e reta local de ±8 tempos.
    A grade neural também vence quando o erro dela fica abaixo de 60% do erro do `.beatmap`.
  - Erro de ajuste NED 0,150 → 0,092; Kiss 0,117 → 0,106 (sem regressão); Spring inalterado (a grade continua a mesma).
- **Andamento dinâmico:** o escritor emite automação de andamento por MasterBar quando o andamento real do compasso
  muda ≥ 1 BPM.
- **Quantização:** janela de antecipação de 0,06 semínima + arredondamento. Ataque 40 ms antes do Tempo 1 fica no
  Tempo 1 (teste).
- **Cursor:** já compensado pela posição do Oboe − latência de saída − 2 quadros de tela + offset visual calibrado.
  O .sf2 toca pelo mesmo relógio.

#### Bug 1 — partitura some ao trocar de pista
- No alphaTab 1.8.4, a renderização é parcial e preguiçosa: a superfície só pede os trechos visíveis no layout/scroll.
  Trocar de pista na mesma partitura não reavalia a área visível. Sair da aba funcionava porque recriava a view.
- Correção:
  - `TrackSwitchWatch` + `ScoreSurfaceKick`: depois de cada troca, a superfície é forçada a redesenhar.
  - Após 1,5 s, se a superfície continua vazia, a view é recriada uma vez, só para a última troca.
- Teste de trocas sequenciais e rápidas: `StudioSyncAuditTest`.

#### Bug 2 — NED fora da mudança para compasso composto
- `TxMeterSections` marca seções em 12/8 onde ≥ 60% dos tempos com golpes do ADTOF são ternários, em ≥ 2 compassos
  seguidos.
  - NED: compassos ~80–106 (130–175 s).
  - Kiss/Spring: nenhum.
- Tudo é gravado nos campos opcionais do próprio `.beatmap v5` (`barNumbers`, `timeSig*`); o formato não mudou.
- O escritor emite os MasterBars com a fórmula de cada seção e ♩ por compasso (12/8 a 146 → ♩ 219).

#### Relatório (`StudioReportShare.kt`)
- Cabeçalho com música, data/hora e perfil em "Transcrição pronta", mais os botões **Copiar** e **Compartilhar**
  (ACTION_SEND text/plain).
- O relatório é salvo em `tx_report.txt`, junto do cache.
- Menu ⋯ → "Ver relatório da transcrição": o bloco de pós-processamento é atualizado a cada troca de perfil.

#### Viabilidade × MuScriptor completo
| Item | Veredito |
|---|---|
| Compensação de latência (−20 ms) | **viável, feito** |
| Grade refinada + andamento por compasso + 12/8 por seção | **viável, feito** |
| Omitir "Outros" (Basic Pitch) quando o MuScriptor já deu teclado/cordas | **viável, feito**. NED: precisão 0,646 → 0,843; recall 0,870 → 0,855 |
| Threads na faixa morna pela medição (Kamelot: 4 thr = 28 ms/token × 6 thr = 32) | **viável, feito** |
| Contexto contínuo / sobreposição das janelas de 5 s | sem ganho medido (nenhum corte excedente na borda) |
| MuScriptor large | **inviável**: o medium já levou 1244 s no S25 para o NED |

## v7.5 — Metrônomo, MAPA DO VS, relógio mestre e UI do Palco (13/12/2026)
Dados do S25: Nothing Ever Dies no Palco dava 142,9 BPM (candidatos 214,3 / 95,2 / 71,4), "3 mudanças de andamento
— mapa variável ativo", confiança 54% no topo e 76% no card, e o cabeçalho do modo foco cortava "Piet…".

### Etapa 1 — grade única e relógio mestre
- **Erro 1 (grade):** o Palco só usava o analisador nativo (SmartBeatFlywheel). O Estúdio já tinha a grade certa
  (Beat This! + refinamento + ADTOF).
  - Correção: `StageGridUnifier` roda a MESMA cadeia ao carregar o VS, com as mesmas peças: `StudioBeatGrid.detect`,
    a regra única `StudioBeatRefine.useNeural` (agora usada também pelo Estúdio) e `TxMeterSections.detectOnBeats`.
  - O resultado é um `.beatmap v5` comum, montado em `UnifiedGrid`/`BeatMapJson`, com batidas reais e compasso por
    batida, só com campos que o formato já tem.
  - Cache por fingerprint do PCM em `files/grid_unified_v75/`. Mapas automáticos antigos não têm cache, então a faixa é
    reanalisada uma vez e o mapa salvo é trocado. Mapa revisado pelo músico nunca é tocado.
  - Sem o pacote Beat This! o motor nativo continua e o painel avisa.
- **Bancada (`tools/transcribe-lab/v74/palco75.py`):** ADTOF no MIX completo, sem separação (2,4 s / 286 s no PC).
  - NED: 146,00 BPM e 12/8 nos c. ~80–100 (mesmo trecho do stem de bateria).
  - Kiss: nenhum compasso composto.
  - Spring: 1 par espúrio de 2 compassos, eliminado pelo mínimo de 4 compassos no Palco.
- **Relógio mestre — auditoria, sem mudar o motor nativo:**
  - Clique, count-in, VS e gravação da Cabine saem do mesmo callback do Oboe, posicionados por contagem de quadros
    (relógios 1–4 do `AudioEngine.cpp`). O contador do clique livre é `double` com resto fracionário, sem deriva.
  - O MP4 segue o timestamp do Oboe com o corretor de deriva da v7.3. Teste novo: 20 min a 120 ppm, erro < 5 ms.
  - A partitura e o clique leem as mesmas batidas (`beatFrames`).
- **Erro 2 (cursor):** a posição do VS anda em degraus do bloco do callback, e o cursor tremia até 1 bloco.
  - Correção: `PlayheadSmoother`. Na simulação com bloco de 10 ms, o tremor cai de ~2,9 ms para ~1 ms, sem deriva em 20 min.

### Etapa 2 — compasso composto, Auto-Sync e controle manual
- **Erro 3 (falso mapa variável):** a polirritmia 3:2 contava como mudança de andamento.
  - Correção: `UnifiedGrid.tempoChanges` só conta mudança real, quando o pulso sai ±4% do patamar por ≥ 8 compassos.
  - O 12/8 vira fórmula por seção: pulso = semínima pontuada, `localSubdivisions` = 3, e o motor já acentua em colcheias.
  - Com o pulso estável, o mapa fica em Andamento Fixo (`LOCKED_GRID`) a 146,0.
- **Erro 4 (Auto-Sync):** o Kotlin nunca escolhia a fonte do Auto-Sync, que ficava presa no VS. Sem VS, ele não ouvia a banda.
  - Correção: `AutoSyncSourcePolicy`/`AutoSyncSourceGuard`. Com VS tocando, o Auto-Sync segue o mapa (microfone fora);
    sem VS, ouve a entrada IN (análise multibanda nativa intacta).
  - -1, +1, ÷2, ×2, TAP e BPM digitado passam por `ManualTempoRule` e desligam o Auto-Sync na hora.
- **MAPA DO VS:** BPM digitado, **Andamento Fixo × Mapa Variável** e compasso **Auto / 4/4 / 3/4 / 6/8 / 12/8**
  (`StageMapEdits`; trocar o compasso não mexe nas batidas).
- **Erro 5 (confiança):** o topo e o card mostravam números diferentes.
  - Correção: `BeatMapTrust`. O número do topo é o do candidato escolhido; o empate 1×/1,5× vira uma explicação.

### Etapa 3 — padrão visual do Mixer
- `StageMixerKit`:
  - painel com borda de 1 dp e cantos de 16/14 dp;
  - botões táteis no estilo M/S;
  - faders ciano com pegador branco de anel ciano;
  - números tabulares (`tnum`).
- `StageMetronomePanel`: LEDs binários e ternários (6/8 e 12/8 em grupos de 3; pulso pontuado com 3 pontinhos).
  Toque no BPM para digitar. Vol. Click no fader do Mixer.
- `StageVsMapPanel`:
  - notas curtas no lugar dos banners amarelos;
  - régua do Tempo 1 com subdivisões (2 no simples, 3 no composto);
  - ajuste fino por fader de ±100 ms.
- `StageFocusBar`: o nome da banda mede primeiro, e o HUD encolhe para "CPU · °C".

### Etapa 4 — testes e DEX
- `StageMasterClockTest`:
  - (a) 146,0 + 12/8 sem falso mapa variável; a mudança real 100→130 continua detectada;
  - (b) grade de 20 min sem arredondamento acumulado; partitura no mesmo frame no início, meio e fim; cursor sem
    deriva; MP4 a 120 ppm; BPM digitado exato;
  - (c) -1/+1/TAP/BPM digitado desligam o Auto-Sync; fonte do Auto-Sync com e sem VS.
- O metrônomo e o MAPA DO VS saíram do `PalcoTab`, que encolhe no DEX. `DownbeatTimelineEditor` (3606 instruções, dívida)
  foi dividido em régua, controles e editor, cada um abaixo do limite.

**Intocados:** núcleo C++ Oboe, sincronia A/V, hot-plug USB, `.onnx`, formato `.beatmap v5`.


## v7.5.1 — correção do 142,85 no motor, auto-cura do mapa e Refazer grade (13/12/2026, PR #20)
Aprovado pelo usuário após a auditoria somente-leitura de 13/12, incluindo mudança no motor nativo, restrita a estes 2 pontos.

### Causa raiz
- `AudioEngine.cpp` (loadVsTrack) fazia `mBeatAnalysisForceVariable = (mMapLockMode == VARIABLE)`.
  - A 1ª análise do NED sai 145,94 VARIABLE (segue a deriva), então toda recarga era forçada.
  - Forçado, o rastreador perde o pulso no trecho 3:2 (razões ~4/3, 5/3, 5/4 do pulso). Mediana 0,420 s (84 hops) → **142,85 + 3 mudanças, conf. 54,2/76,4**, igual ao S25.
- Tabela por 10 s, NED × ADTOF:
  - andamento real constante em 146,0 (fase ±6 ms);
  - Fixo 142,85: +102 ms em 0:05 → +5,9 s no fim;
  - mapa forçado: certo até o c. 88, diverge em 2:26 → +46 s.
- Não causam deriva:
  - `convertToStereo48k` (razão exata);
  - atraso do codificador MediaCodec (constante ~23 ms);
  - relógio Oboe (conta quadros).
- Estúdio:
  - `fitError` dá a volta a cada semicolcheia e não enxerga batidas perdidas;
  - o mapa forçado do Kiss (0,118 × 0,107) ficava, mesmo perdendo 4 batidas.

### Correções
1. **Nativo:**
   - carregar VS → `mBeatAnalysisForceVariable = false` (forçado só via `reanalyzeCurrentVs(true)`);
   - `SmartBeatFlywheel::dominantIntervalSec` (janela ±3% mais densa, ≥25% dos intervalos) substitui a mediana
     quantizada pelo hop quando discordam >1%;
   - no ramo forçado, razões métricas 4:3/3:4/5:3/3:5/5:4/4:5 (±2%) são dobradas para o pulso.
2. **Palco:**
   - `StageGridHeal` (assinatura: metades concordam ≤1,5% e principal >1,5% fora);
   - `decide`: AUTO_HEAL sem edição intencional; ASK com `typedBpm`/`meter`/`meterAuto` ou outro BPM;
   - Fixo/Variável via `healthyFixedBpm`;
   - botão **⟳ Recalcular grade** (`StageGridUnifier.invalidate`), análise em `Dispatchers.IO`;
   - persistência volta a gravar após publicar/curar.
3. **Estúdio:**
   - `StudioBeatRefine.beatCountDrift` (mediana de Δbatidas por janela de 10 s, alinhada nos 8 s iniciais) e
     `chooseNeural` (grade neural estável ganha com ≥0,5 batida de diferença), no Estúdio e no Palco;
   - `StudioTxRegrid`: menu "Refazer grade da partitura": requantiza a captura salva (sem MuScriptor), remapeia a cifra
     no tempo, grava partitura + `grid.json` + `tx_raw.bin` + `tx_report.txt`; recusa mapa ausente, corrompido ou não confiável;
   - `TxTitle.full`: título completo da faixa no relatório.

### Bancada (`/home/claude/bench/audit75`, arquivos protegidos só locais)
| Faixa | normal antes → depois | forçado antes → depois | grade escolhida no Palco |
|---|---|---|---|
| Nothing Ever Dies | 145,94 → 145,94 | 142,85 (3 mud.) → **146,30 (0 mud., ≤10 ms)** | neural (perde 3 batidas no motor) |
| Kiss | 121,39 → 121,39 | 3 mud. → 3 mud. (caminho forçado inalcançável) | motor (0 batidas de diferença) |
| Spring | 100 → 100 | inalterado | motor (Beat This! 3,24× recusado pela trava de oitava) |

Limitação conhecida: o motor sem forçar ainda perde 2–3 batidas no NED c. 73–95. Com o Beat This! instalado, a grade
unificada cobre (regra da contagem).

### Testes
- `app/src/test/cpp/flywheel_test.cpp`: 250 s sintéticos a 146 BPM com 60 s de 3 contra 4.
  - Normal ≈146 ou ≈219 (o sintético é ambíguo); forçado ≈146; 0 mudanças nos dois.
  - O cabeçalho antigo falha com 6 mudanças.
- `StageGridHealTest`: assinatura, AUTO_HEAL/ASK/NONE, Fixo/Variável sem o BPM corrompido, contagem × encaixe,
  remapeamento da cifra, título.
- dex-guard ≤ 120 registradores, baseline sem crescer.


## v7.5.2 — calibração final: Mapa Variável padrão, anti-jitter do 12/8 e Virada Composta (14/12/2026, PR #20)
Teste real no S25 (run 49196749726): o Mapa Variável superou o Andamento Fixo (~97% em Nothing Ever Dies). Sobrava uma
oscilação de ~10–15 ms no trecho composto (12/8, c. 79–107).

### Causa da oscilação
Na polirritmia 3:2 a grade do Beat This! acumula intervalos 1–2 ms mais longos durante ~12 batidas. O clique escorrega
até 17 ms em relação ao pulso real (c. 87–90) e volta de uma vez (−3,9 ms no c. 90). Não é ruído de batida a batida:
o serrilhado dos intervalos era de só ≤ 2 ms.

### O que foi calibrado
- `StageGridUnify.kt`:
  - a grade unificada abre em `MAP_MODE_VARIABLE_MAP`;
  - `StageMapEdit.Variable` grava o modo variável (antes herdava o modo travado da grade);
  - motor `beat_this+adtof/v7.5.2`; resumo com "suavizado, máx. X ms".
- `StageCompoundSmooth.kt` (novo), só nos trechos compostos:
  1. fase = mediana dos desvios dos golpes ADTOF às colcheias de tercina em ±2 batidas (≥ 6 golpes), menos a mesma
     relação fora dos trechos, limitada a ±30 ms;
  2. reta local nas janelas de 4 batidas que contêm a batida (média das retas);
  3. rampa de 4 batidas na entrada e na saída.
- `StageGridUnifier.kt`: cache `grid_unified_v752` (cada áudio é refeito uma vez).
- `StageGridHeal.kt`: um "Mapa Variável" salvo sobre a grade v7.5 é refeito sozinho na grade nova.
- `CompoundTurnRule.hpp` (novo) + `AudioEngine.cpp/.h` + `jni_bridge.cpp`, regra do clique:
  - trecho composto numa faixa simples: Sub ≥ 2 → 3, Sub 1 → 1;
  - Tempo 1 da entrada/saída a 1850 Hz / 50 ms (acento normal: 1500 Hz / 42 ms);
  - OFF ou compasso manual: Sub e acentos do 4/4;
  - faixa inteira em 6/8 ou 12/8: comportamento anterior;
  - o relógio do mapa, a fase e o BPM não mudam.
- `StageCompoundTurn.kt` (novo) + `StageMetronomePanel.kt`:
  - chave **Virada Composta: ON / OFF** (TactileButton ciano) no card Ajustes do Click, com linha de ajuda; o resumo
    do card mostra "Virada ON/OFF";
  - preferência salva e enviada ao motor no início;
  - LEDs: 4 grupos de 3 (12/8) ou 2 de 3 (6/8) com ON; 4/4 com OFF.

### Bancada (`/home/claude/bench/v752`, port 1:1 em `smooth.py`; arquivos protegidos só locais)
- Pulso real: reta robusta dos golpes ADTOF dos c. 60–135 = **146,004 BPM**.
- Clique × banda = |mediana dos desvios dos golpes do compasso|. ADTOF em quadros de 10 ms, então esse é o piso de
  medida (±2–3 ms).

| c. | clique×banda antes | depois | clique×pulso 146,0 antes | depois | oscilação do intervalo antes | depois |
|---|---|---|---|---|---|---|
| 75 | 2.4 | 2.4 | 1.9 | 1.9 | 0.4 | 0.4 |
| 76 | 5.3 | 5.3 | 2.6 | 2.6 | 0.8 | 0.8 |
| 77 | — | — | 2.9 | 2.9 | 0.8 | 0.8 |
| 78 | 2.4 | 2.4 | 1.6 | 1.6 | 0.8 | 1.9 |
| 79 (12/8) | 2.9 | 1.9 | 0.7 | 2.2 | 0.8 | 1.8 |
| 80 (12/8) | 3.5 | 0.3 | 3.0 | 5.9 | 2.0 | 1.2 |
| 81 (12/8) | 0.9 | 0.2 | 4.0 | 4.5 | 1.5 | 1.3 |
| 82 (12/8) | 1.7 | 0.1 | 2.1 | 4.1 | 0.8 | 0.8 |
| 83 (12/8) | 2.9 | 1.4 | 3.1 | 4.8 | 0.8 | 0.5 |
| 84 (12/8) | 0.6 | 0.7 | 3.2 | 5.0 | 1.5 | 1.6 |
| 85 (12/8) | 6.5 | 1.6 | 2.5 | 7.0 | 2.0 | 1.3 |
| 86 (12/8) | 0.5 | 0.4 | 4.7 | 4.9 | 2.0 | 1.4 |
| 87 (12/8) | 0.6 | 2.4 | 10.3 | 6.1 | 2.0 | 3.2 |
| 88 (12/8) | 14.7 | 1.3 | 13.6 | 2.2 | 2.0 | 2.2 |
| 89 (12/8) | 10.4 | 0.2 | 16.5 | 6.4 | 1.6 | 1.1 |
| 90 (12/8) | 9.3 | 1.4 | 17.1 | 7.2 | 3.9 | 1.6 |
| 91 (12/8) | 0.5 | 1.9 | 7.5 | 4.3 | 3.2 | 1.2 |
| 92 (12/8) | 1.2 | 0.4 | 4.2 | 4.8 | 0.0 | 1.1 |
| 93 (12/8) | 1.8 | 1.3 | 4.2 | 5.0 | 0.0 | 3.0 |
| 94 (12/8) | 8.6 | 1.7 | 4.1 | 2.9 | 0.0 | 1.6 |
| 95 (12/8) | 3.3 | 0.3 | 4.0 | 1.0 | 0.0 | 1.3 |
| 96 (12/8) | 6.1 | 0.1 | 3.9 | 2.3 | 0.0 | 1.7 |
| 97 (12/8) | 1.2 | 0.6 | 3.8 | 2.3 | 0.0 | 1.2 |
| 98 (12/8) | 4.4 | 0.3 | 3.8 | 3.1 | 0.0 | 1.3 |
| 99 (12/8) | 7.2 | 0.1 | 3.7 | 3.6 | 0.0 | 1.9 |
| 100 (12/8) | 1.8 | 0.3 | 3.6 | 1.5 | 0.0 | 1.3 |
| 101 (12/8) | 6.0 | 0.3 | 3.5 | 2.5 | 0.0 | 1.8 |
| 102 (12/8) | 0.3 | 1.4 | 3.4 | 2.7 | 0.0 | 2.2 |
| 103 (12/8) | 2.0 | 0.1 | 3.4 | 1.4 | 0.0 | 0.8 |
| 104 (12/8) | 5.7 | 1.3 | 3.3 | 1.9 | 0.0 | 1.6 |
| 105 (12/8) | 1.3 | 1.0 | 3.2 | 1.8 | 0.0 | 1.0 |
| 106 (12/8) | 3.1 | 0.6 | 3.1 | 0.6 | 0.0 | 0.3 |
| 107 (12/8) | 6.6 | 3.6 | 3.0 | 0.9 | 0.0 | 0.4 |
| 108 (12/8) | 0.5 | 0.6 | 3.0 | 2.6 | 0.0 | 0.7 |
| 109 | 4.0 | 4.1 | 2.9 | 2.9 | 0.0 | 0.2 |
| 110 | 0.7 | 0.7 | 2.8 | 3.0 | 0.0 | 0.9 |
| 111 | 1.7 | 0.1 | 2.7 | 1.1 | 0.0 | 0.9 |
| 112 | 5.2 | 1.7 | 2.6 | 1.7 | 0.0 | 1.5 |

- **Resumo do trecho 12/8 (c. 79–108):**
  - clique × banda: média 3,9 → **0,9 ms**, pior compasso 14,7 → **3,6 ms**;
  - oscilação do intervalo: pior 3,9 → 3,2 ms;
  - clique × reta 146,0: média 5,0 → 3,5 ms. Pior: 17,1 → 7,2 ms no c. 90, onde a própria bateria está ~6 ms
    adiantada em relação à reta. O clique segue a gravação, como pedido.
- **Fronteiras:**
  - intervalos no c. 79 e no c. 108 variam ≤ 1,3 ms (sem salto de fase);
  - c. 110–124 e 126–133 (outros trechos compostos detectados na bancada) também sem salto.
- **Outras faixas:** Kiss e Spring não têm trecho composto, então a grade fica idêntica (0 batidas alteradas).

### Testes
- `compound_turn_test.cpp` (host):
  - com ON + Sub 2x: 12 tiques no compasso 12/8 e virada só nos c. 79 e 108;
  - com ON + Sub 1x: sem tercina;
  - OFF e compasso manual = 4/4;
  - faixa 12/8 inteira inalterada.
- `StageCompoundSmoothTest`:
  - (a) sintético com o desvio do S25 (18 ms): resíduo < 3 ms e intervalos < 2,5 ms;
  - (b) nada muda fora do trecho; intervalos junto ao c. 79/108 < 2 ms; 146 BPM nos dois lados;
  - (c) LEDs 4×3, 2×3 e 4/4; Mapa Variável padrão; Fixo como opção; refazer o Variável sobre a grade v7.5.
- `StageMasterClockTest`: a grade unificada do NED agora é Variável, com 0 mudanças de andamento.


## v7.6 — Fase 2: Virada Composta audível, oitava/Tempo 1 pelo ADTOF e editor de grade (14/12/2026, PR #20)

### 1. Virada Composta (por que não se ouvia no S25)
- **Causas:**
  - o botão Compasso em 4/4 ligava o "compasso manual" do motor e cancelava a virada;
  - com Sub desligado o único sinal era um acento 1850 Hz × 1500 Hz, discreto demais.
- **Correções em `CompoundTurnRule.hpp` e `AudioEngine.cpp`:**
  - `meterForced` só cancela com um compasso DIFERENTE do mapa;
  - acento duplo no Tempo 1 da virada: 2000 Hz / 60 ms + 2600 Hz / 40 ms, 70 ms depois, ganho 0,95;
  - tercinas do trecho com ganho 0,62 (pulso 0,75; subdivisão comum 0,45);
  - os LEDs usam o mesmo estado do motor.
- **`tools/beatmap-lab/virada_sim.cpp`** (motor completo, Oboe simulado, mapa 4/4 + 12/8 nos c. 79–107, c. 75–112):

| Caso | v7.5.2 | v7.6 |
|---|---|---|
| ON, Sub 2x | virada c. 79/108 sem 2º golpe | acento duplo c. 79 e 108; 348 tiques (3 por pulso); desvio 0,06 ms |
| ON, Sub 1x | virada sem 2º golpe | acento duplo c. 79 e 108; 116 pulsos |
| ON + Compasso 4/4 no botão | **nenhuma virada, 2 por pulso** (o caso do S25) | acento duplo c. 79 e 108; tercinas |
| OFF | 4/4 | 4/4 (sem mudança) |

### 2. Oitava pelo ADTOF (`StageDrumKit.kt`: `DrumOctave`)
- **Problema:** o analisador nativo dá 85,01 em *When the Lights Are Down*, e a trava de oitava dobrava o Beat This!
  (~170) para 85.
- **Regra:** com a grade lenta S e a rápida F = 2S em 160–195 BPM, F vence quando:
  - a caixa está em ≥ 60% dos tempos (ou dos "e") de S;
  - e (a outra fase tem < metade disso ou o bumbo tem ≥ 1,5 golpe por tempo de F).
- **Kamelot:** caixa 0,69 / 0,49, bumbo 2,74 → **170**.
- **Outras faixas:** NED (292), Kiss (243) e Spring (200) estão fora da faixa e nem são avaliadas.
- **No Palco:** o ADTOF roda antes do Beat This!, a trava de oitava usa o BPM dobrado e a grade neural vence a do motor.
- **Meio-tempo dentro da faixa:** o Beat This! cai em meio-tempo em 118–158 s e no final do Kamelot. O preenchimento
  de lacunas do `detect` refaz essas batidas e a grade fica em 170,0 de ponta a ponta.

### 3. Tempo 1 pela bateria (`DrumAnchor`)
- **Regra:**
  - entrada = 1ª janela com ≥ 6 de 8 tempos com bumbo/caixa;
  - fase = bumbo no 1/3, caixa no 2/4 e prato no 1;
  - troca a fase do Beat This! só com folga: paridade 10%, 1 × 3 pelo prato 8%;
  - régua projetada até 0:00 numa introdução livre.
- **Bancada:** NED, Kiss e Kamelot concordam com o Beat This!, então 0 mudanças. Com fase errada simulada (2 em vez
  de 1), a correção é feita.

### 4. MAPA DO VS limpo + editor de grade
- **`StageVsMapPanel.kt`:**
  - grade unificada automática: só "170 BPM • 4/4 • Sincronizado" e **Ajustar grade**;
  - alertas, candidatos e controles ficam dentro dele;
  - revisão manual ou grade do motor abrem o painel completo.
- **`StageBeatgridEditor.kt`:**
  - onda real em 3 bandas (`StageWaveBands.kt`: graves < 150 Hz vermelho-laranja, médios verde-amarelo, agudos
    > 2,5 kHz azul-branco, pico a cada 10 ms);
  - linha dourada grossa no Tempo 1 com "c. N" (e "12/8"), linhas ciano nos tempos 2–4;
  - agulha do VS a ~30 Hz, arraste horizontal, toque para ouvir dali.
- **Barra de transporte colada na onda:**
  - ▶ Tocar / ⏹ Parar (VS + Clique do 1º compasso visível);
  - Loop 2 comp.;
  - Cravar Tempo 1 agora (a batida mais perto vira Tempo 1 e a grade desliza até o toque);
  - ◀/▶ 1 tempo (rótulos giram, batidas paradas);
  - Ajuste fino ±50 ms.
  - Tudo pelo caminho comum (`StageMapEdit.Rotate/Crave/Nudge` → `BeatgridOps`).
- **Loops quantizados e Hot Cues (`StageLoopCues.kt`):**
  - loops de 1/2/4/8 compassos e 4 Hot Cues por áudio, salvos e cravados na cabeça do compasso;
  - saltos para as seções do mapa;
  - estado fora do StageReaperApp/PalcoTab, então a dívida do DEX não cresce.

### 5. Bancada das 4 músicas (`tools/transcribe-lab/v76`, áudio só local)
| Música | Motor nativo | Grade final | BPM | Tempo 1 | Clique × bateria (média / pior, janelas de 4 comp.) | Compasso composto |
|---|---|---|---|---|---|---|
| Nothing Ever Dies | 145,94 | Beat This! + ADTOF | 146,1 | 0,397 s (bateria confirma) | 1,3 / 9,0 ms | 12/8 c. 79–108 (+110–124, 126–133); virada c. 79 e 108 |
| When the Lights Are Down | 85,01 | Beat This! + ADTOF (oitava ×2) | **170,0** | 0,363 s (bateria confirma) | 3,0 / 8,8 ms | — |
| Creatures of the Night | 121,39 | motor | 121,39 | 1,520 s | 2,3 / 7,3 ms | — |
| Spring Yard Zone | 99,99 | motor | 99,99 | 1,285 s | 5,1 / 9,0 ms | — |

NED, Kiss e Spring são idênticos à v7.5.2: mesma grade, BPM, Tempo 1 e trechos compostos.

### Testes
- `compound_turn_test.cpp`: `meterForced`, ganhos, eco antes da tercina a 240 BPM.
- `StageV76Test`:
  - oitava 85 → 170 só no metal rápido (balada 85 e as outras 3 faixas mantêm);
  - Tempo 1 pela bateria e régua até 0:00;
  - girar, deslizar e cravar sem mudar o BPM;
  - loops 1/2/4/8 e cues na cabeça do compasso;
  - seções 12/8 e 4/4;
  - onda separando graves e agudos.


## v7.6.1 — implementação do que a auditoria de 14/12 comprovou (PR #20)

### Bancada (`tools/transcribe-lab/v761/bench761.py`; áudio só local)
| Música | Motor | Grade | BPM | Tempo 1 | Deriva bateria × reta | Desvio × bateria (média / pior) | Oscilação máx. | 12/8 |
|---|---|---|---|---|---|---|---|---|
| Nothing Ever Dies | 145,94 | **reta (Andamento Fixo)** | **145,999** | 0,397 s | 5,7 ms | 0,92 / 5,7 ms (v7.6: 1,35 / 9,0) | 0 (v7.6: 35,5) | c. 79–133 contínuo; aviso c. 78 |
| When the Lights Are Down | 85,01 (×2) | **reta (Andamento Fixo)** | **169,994** | 0,379 s | 4,7 ms | 1,40 / 4,7 ms (v7.6: 2,93 / 8,8) | 0 (v7.6: 309) | — |
| Creatures of the Night | 121,39 | Mapa Variável (motor) | 121,39 | 1,520 s | 39,0 ms | 2,35 / 7,3 ms (igual) | 17,0 (igual) | — |
| Spring Yard Zone | 99,99 | motor (já reta) | 99,99 | 1,285 s | 9,0 ms | 5,07 / 9,0 ms (igual) | 0,02 | — |
| Sintético ao vivo ±3% | — | Mapa Variável | 120 ±3% | — | 72,6 ms | 0,55 / 1,2 ms (a reta seria 72,6) | — | — |

### O que mudou
- **`StudioBeatGrid.dropSpurious`:**
  - remove do par colado (< 35% do intervalo mediano) o pico que deixa o vizinho mais perto de um número inteiro
    de batidas;
  - Kamelot: 620 → 618 batidas brutas;
  - NED (11 picos no 3:2 bruto) e Kiss: grade final idêntica (0,000 ms).
- **`SteadyGrid` (`StageCompoundSmooth.kt`):**
  - reta robusta (rejeição MAD × 3,5, piso 4 ms);
  - deriva = pior |mediana| de bumbo/caixa até a colcheia, em janelas de 4 compassos.
  - < 15 ms → `MAP_MODE_LOCKED_GRID` com a reta.
  - Medir pela bateria (não pelas batidas) evita que o erro da própria grade (calombo de 17 ms no 3:2 do NED)
    pareça deriva da música.
- **`CompoundTurnRule.isPreCueDownbeat` + `AudioEngine`:**
  - Tempo 1 do compasso anterior à entrada no trecho composto: clique normal + tic de 2600 Hz / 30 ms, ganho 0,45,
    70 ms depois;
  - só na entrada; desliga com Virada Composta OFF ou compasso manual diferente;
  - `virada_sim.cpp`: aviso só no c. 78, viradas nos c. 79 e 108, 0 com OFF.
- **12/8 contínuo:** a regra de ponte de 1 compasso já unia o c. 109 (virada reta) aos vizinhos ternários.
  `StageV761Test` agora garante c. 79–133 contínuo.
- **UI (`StageVsMapPanel.kt`, `StageBeatgridEditor.kt`):**
  - sem LOOP/cues duplicados e sem os botões legados;
  - o ajuste fino usa o caminho do Tempo 1;
  - os cues de seção usam o seek do Palco;
  - o painel abre recolhido em qualquer estado.

### Auditoria (simulação, nada no app): Modo Passagem de Som + 4 barras espectrais
- **Simulação:**
  - stems HTDemucs de NED, Kiss e Spring, 20 s do trecho mais forte;
  - soma mono como a Joyo Momix;
  - 4 bandas Butterworth (40–140 / 140–500 / 0,5–3,5k / 3,5–10,5k, limitada pelo Nyquist dos stems);
  - alvo ruído rosa;
  - desequilíbrios de ±6 dB por instrumento.
- **Alvo absoluto:**
  - masters profissionais já ficam a −5,5 / −6,5 / −10,3 dB do rosa em Brilho e até +4,8 dB em Graves;
  - a dispersão entre músicas é do tamanho do efeito a detectar;
  - resultado: falso positivo garantido.
- **Antes × Depois por banda:**
  - acerta bumbo e pratos;
  - baixo +6 aparece mais em 140–500 que em 40–140 (a crista dos graves separa bumbo de baixo: +0,8 a +1,0 × −0,4
    a −1,7 dB);
  - voz e guitarra sobem as mesmas bandas e são indistinguíveis na soma mono;
  - acerto 8/15 casos válidos.
- **Clipagem (> −1,5 dBFS) e medidor individual em −12 dBFS:** confiáveis, mas não trazem ganho prático sobre os
  medidores da XR12.
- **Alternativa testada: HTDemucs (já no app) na captura de 20 s** (14 s de CPU na bancada):
  - Voz −6 → vocal −8,2 dB;
  - Guitarra +6 → guitarra +7,4 dB;
  - Baixo +6 → baixo +5,6 dB (stem "outros" quase vazio pulou +12,3: precisa de piso de energia).
- **Veredito:**
  - **4 barras na soma mono: não compensa**;
  - assistente por stems (HTDemucs, Antes × Depois): viável com ressalvas, a decidir.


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

## v7.6.8 — Estúdio: rótulo pelo stem HD, grade do Palco na partitura, andamento à prova de rubato e teclado em pauta dupla (15/12, concluída — Release V7.4, PR #20 na `main`)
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

## v7.6.7 — MuScriptor fp32 e isolamento entre músicas (15/12, PR #20)

| # | Achado | Correção (Kotlin; `AudioEngine.cpp` e Palco intactos) |
|---|---|---|
| 1 | S25 com XNNPACK: "MuScriptor ouviu: piano 1873 · bateria 22" (0 guitarra/baixo/voz). Bancada em CPU fp32 com o mesmo medium e MIDI oficial do site: voz, guitarra, baixo e bateria presentes | `MuAccel.lm`: decodificador sempre em CPUExecutionProvider fp32 (sem XNNPACK) |
| 2 | MIDI oficial: 5 faixas (programas 2, 52, 29, 33, bateria), 2587 notas; o app mapeia todas, só a voz perdia 2 notas na nota 34 | extensão da voz 34–88 |
| 3 | Relatório de *When the Lights Are Down* idêntico ao de *Abandoned*: mesmo áudio transcrito. VS da biblioteca do Palco ("override", sem vínculo) entrava no Estúdio da música ativa | `StudioVsGuard`: transcrição/stems só com o VS vinculado à música; relatório abre com nome · duração · impressão digital do VS |
| 4 | `StudioCalibRun` ainda lia `vs22.f32` sem carimbo | `TxDerived.vs22` também na recalibração |

- **Desempenho:** em CPU fp32, a bancada (x86, 2 threads) leva ~8 s por bloco de 5 s. O tempo no S25 em CPU fp32 com
  6 threads ainda precisa ser medido no aparelho; a linha do motor no relatório mostra "CPU (n threads)".

## v7.6.6 — varredura do Estúdio: MuScriptor, RAM, caches e sobras (15/12, PR #20)

| # | Achado | Correção (Kotlin; `AudioEngine.cpp` e Palco intactos) |
|---|---|---|
| 1 | O corte da v7.6.5 jogaria fora baixo/guitarra/voz que entram depois da metade (*Abandoned*: MuScriptor medium na bancada → Baixo 102, Guitarra 114, Voz 141, a partir de 180 s) | `MuEarlyCut` removido |
| 2 | Folga fixa de 1,2 GB (maior que o medium): "RAM livre 1.8 GB < 1.8 GB" barrou o medium no *When the Lights Are Down* | pesos ×2 + KV (0,97 GB) + max(limite de memória baixa, 512 MB); 3 leituras / 2 s; 2 casas decimais + total/limite |
| 3 | Relatório sem saber o que o MuScriptor ouviu (S25: 1895 notas, 0 nas pistas; não reproduzido na bancada) | `MuPost.programSummary`: contagem por família GM |
| 4 | `vs22.f32` e `*_harm.f32` reaproveitados só por existir (VS trocado / nova separação / arquivo truncado) | `TxDerived`: carimbo da origem no nome, `.tmp` → rename, órfãos apagados |
| 5 | Provisório (~230 MB) e `.part` sobravam se o processo morresse | `StudioStems.sweepOrphans` no início de cada trabalho |
| 6 | "6 stems" × "sem stems" sem explicação; RMVPE rotulado "PESTO" | `StudioStems.Published` com o motivo; `Ledger.Entry.engine` |
| 7 | Tela apagada travava em 4 threads (299 s em *Abandoned*) | segundo plano → 6 threads; ≥ 46 °C → 4 (inalterado) |

## v7.6.5 — Estúdio no S25: tela, segundo plano, MuScriptor e sincronia (15/12, PR #20)

| # | Achado na auditoria | Correção (Kotlin; C++ e grade do Palco intactos) |
|---|---|---|
| 1 | `OledRules.keepScreenOn` soltava a flag com transcrição rodando e player parado, mesmo com "Tela:ON" (a flag já ficava na raiz `StageReaperApp`) | regra nova: OLED ou vídeo ou **transcrição/stems** ou "Tela:ON" ⇒ acesa; termina o trabalho, volta só o "Tela" |
| 2 | ForegroundService `dataSync` + `PARTIAL_WAKE_LOCK` + gravação atômica já existiam (v7.3). "6 stems" × "sem stems" = cache da transcrição × stems de reprodução | a separação da transcrição grava também a saída estéreo (pasta provisória); só depois da transcrição salva vira stems 48 kHz (`.part` → rename). Cancelada ou falha: provisório apagado. Sem espaço: segue sem stems. `grid.json` antiga apagada quando não há grade nova |
| 3 | MuScriptor medium 299 s → 0 notas das pistas pedidas (*Abandoned*: o que ele ouviu era teclado, que vem do Transkun) | `MuEarlyCut`: metade dos blocos, ≥ 150 notas de outros e 0 das pedidas ⇒ para; as pistas vão direto ao Basic Pitch/PESTO/RMVPE |
| 4 | O Estúdio refazia o Beat This! e trocava a grade validada pela neural crua; na intro rubato, compassos a 151,9–266,7 BPM | `TxGridSource.lockToPalco`: grade unificada do Palco ou revisão manual = grade da partitura (sem Beat This! de novo, sem `BarPhase` mexendo no Tempo 1). Todos os motores já convertiam segundos → ticks pela mesma `grid.quarterAt` |
| 5 | Synth: eventos em quadros do VS pelos sync points do cursor (`StudioMidi.TickMapper`), no mesmo playhead nativo do VS e dos stems | sem mudança de código; testado: o ajuste fino move cursor e synth juntos, e com a grade do Palco nenhuma nota passa de 60 ms do áudio |

- **Limites:**
  - Velocidade (Tempo %) e loop agem no playhead nativo e não foram alterados nem medidos nesta entrega.
  - O corte do MuScriptor perde uma pista que só entra depois da metade da música; ela vai ao motor embutido, como já
    acontecia quando o MuScriptor devolvia 0 notas.
- **Calibradas:**
  - Kiss e Spring usam o mapa do motor (não unificado): fluxo de grade inalterado.
  - NED e Kamelot passam a transcrever na grade unificada do Palco.

## v7.6.4 — fallback do REJECTED para o Beat This! validado pelo ADTOF (auditoria de *Abandoned*, 14/12, PR #20)

### Diagnóstico (offline, áudio só local)
- O analisador nativo reproduz a tela do S25: 111,3 (71%), 222,6, 167,0, 74,2 e 55,7 BPM, todos sem relação com o
  pulso real.
- ADTOF e Beat This! mostram:
  - nenhum golpe de bateria em 0–140 s (rubato);
  - pulso de 0,444 s (135 BPM);
  - ciclo de 3 pulsos em 150–186 s (3/4) e de 4 pulsos em 189–219 s (4/4);
  - 7/8 nunca vence (concentração ≤ 0,45 contra 1,20–1,39).
- Na grade nativa, 72% dos golpes ficam a mais de 30 ms da colcheia, com mediana de 60 ms.
- Caminho no app:
  1. `refBpm` 111,3;
  2. Beat This! 130,4 de mediana, razão 1,172 → `BpmOctaveLock` REJECTED;
  3. `DrumOctave` fora da faixa 160–195;
  4. grade do motor mantida.
- O Steady-First nem roda, e a Virada Composta (tercinas dentro do 4/4) não se aplica.

### Correção (Kotlin, `StageGridUnifier.rescueRejected` + `RejectRescue`)
| Regra | Valor |
|---|---|
| Quando | `fold == REJECTED` e ADTOF instalado |
| Segunda passada | `StudioBeatGrid.detect(…, refBpm = null)` |
| Aceita se | erro ADTOF livre ≤ 0,5 × erro da grade nativa **e** ≤ 0,10, ≥ 64 golpes, BPM 40–250 |
| Senão | "Grade do motor mantida" (como antes) |

| Faixa | fold | ADTOF livre × nativa | Resultado |
|---|---|---|---|
| Nothing Ever Dies | SAME (1,028) | — | inalterado |
| When the Lights Are Down | SAME (1,008, oitava ×2) | — | inalterado |
| Creatures of the Night | SAME (0,989) | — | inalterado |
| Spring Yard Zone | REJECTED (3,53) | 0,248 × 0,194 | recusa → motor (inalterado) |
| Abandoned | REJECTED (1,225) | 0,054 × 0,233 | **aceita → 135 BPM** |

- **Custo:** uma segunda passada do Beat This! só nas faixas REJECTED, dentro do limite de 150 s. Uma análise sem
  resultado não se repete na sessão (`StageGridCache.Session`).

## v7.6.3 — mapa unificado no motor em todos os caminhos de carga (auditoria de 14/12, 16:12, PR #20)

### Causa raiz do 85 que sobrou na v7.6.2
- `MainActivity` (efeito de carga do VS) resolve o BPM pelo mapa **do motor** (`trustedThreePass`). O painel MAPA DO VS
  mostra o mapa **salvo na faixa**.
- Três caminhos de `StageGridUnifier.ensureOnIo` deixavam no motor o nativo de 85 (confiável):
  1. import do cache sem conferir `gridEngine`, com a pasta `grid_unified_v761` mantida (caches envenenados pela v7.6.1);
  2. `chosen?.json ?: nativeJson` gravando o nativo no cache quando a análise não dava resultado;
  3. timeout, que só saía.
- Além disso, o BPM inicial vinha do `manualBpm` legado (85) e o Play durante a análise pegava o 85 do motor.

### Correção (Kotlin; C++ e algoritmos de grade intactos)
| Item | Mudança |
|---|---|
| 1 | `DIR = grid_unified_v763`; pastas `grid_unified_*` antigas apagadas uma vez por processo; o cache só importa JSON com `gridEngine` começando por `beat_this+adtof/`, e o resto é apagado e reanalisado |
| 2 | o cache grava só o `chosen` (`StageGridCache.cacheable`); o `nativeJson` nunca é gravado |
| 3 | timeout ou sem resultado: o automático unificado salvo com o mesmo fingerprint é importado como reserva (sem `markPublished`, então o persist não regrava); sem reserva, mantém o comportamento anterior |
| 4 | `bpm` inicial = `StageGridCache.initialBpm` (revisão manual válida > automático unificado confiável > música > banda); Play durante a análise usa `StageGridUnifier.bpmDuringAnalysis` |

### Efeitos colaterais revisados
- **Laço de reanálise:** `StageGridCache.Session` marca a análise sem resultado e a carga seguinte na mesma sessão vai
  direto à reserva. "Recalcular grade" (`invalidate`) libera.
- **UI no Play:** o Play já roda em `scope.launch`. A troca só lê um `@Volatile`, e o JSON do BPM inicial é lido uma
  vez por composição (`remember`).
- **`UnifiedGrid.ENGINE` mantido:** mudar o nome do motor faria a auto-cura descartar revisões manuais "Mapa Variável".

## v7.6.2 — correção do fluxo real do app (auditoria de 14/12 no S25, PR #20)

### Causa raiz (comprovada no motor completo, `tools/beatmap-lab/clock_states_sim.cpp`)
- **(a) Kamelot abria em 85:**
  - o efeito de carga do VS (`MainActivity`) dava prioridade ao BPM manual salvo na música (85) sobre o mapa;
  - o Auto-Sync começa desligado (`MainActivity:1098`, `AudioEngine.h:292`);
  - o motor só segue o mapa (Relógio 2) com Auto-Sync ligado ou com |BPM − mapa| ≤ 0,05, então caía no Relógio 3
    (grade reta a 85, ancorada no mapa).
- **(b) Salto para 170:** Cravar e ±1 tempo chamam `lockTempoAfterMapReview(forceBpm = true)` →
  `setManualBpm(169,994)` → Relógio 2.
- **(c) Oscilações:**
  - BPM arredondado fora de 0,05 do mapa cai no Relógio 3 e deriva (D: −55,8 ms/min; Kiss 121 × 121,39: +191,2 ms/min);
  - o Ajuste fino reconstruía a grade reta sem os trechos 12/8 (`buildLockedGrid` com `barArrays = null`).

### Correções
| Item | Arquivo | O que faz |
|---|---|---|
| 1 | `StageMasterClock.kt` (`StageTempoResolve`), `MainActivity.kt` | Mapa confiável > BPM da música > BPM salvo do VS > banda > 120. A cadeia `?:` do lambda da carga virou uma chamada. Aviso "BPM salvo da música (85) ignorado: mapa 169,994" no MAPA DO VS. |
| 2 | `MainActivity.saveBeatMapDownbeat` | `forceBpm = true` |
| 3 | `BeatMapReviewEditor.withDownbeat` | Grade reta → `BeatgridOps.crave` (desliza, mantém barArrays e 12/8); `buildLockedGrid` só de reserva |
| 4 | `StageGridUnifier.ensureOnIo` | Timeout ≠ decisão: nada vai para o cache e o mapa não é publicado como automático |
| 5 | `StageStudioExtensions.loadCachedVsToEngine` | `StageLoopCues.clearLoop()` + `setVsLoop(false)` na troca de faixa |
| 6 | `MapClockRule.hpp` + `AudioEngine.cpp` | Relógio 2 com até 0,5 BPM de diferença; ±1/TAP (≥ 1 BPM) continuam no Relógio 3 |

### Motor completo (60 s, Auto-Sync desligado como ao abrir o app)
| Caso | v7.6.1 | v7.6.2 |
|---|---|---|
| A — Kamelot com 85 salvo | 85,0 BPM (Relógio 3) | 169,994 BPM, desvio 0,0 ms |
| B — depois de Cravar / Ajuste fino | 169,994 (só Cravar/±1) | 169,994, 0,0 ms (todo ajuste) |
| C — 170 × mapa 169,994 | 169,994, 0,0 ms | 169,994, 0,0 ms |
| D — 170 × mapa variável 169,84 | 170,000, **−55,8 ms** | 169,840, **0,0 ms** |
| Kiss — 121 × 121,39 | 121,000, **+191,2 ms** | 121,390, **0,0 ms** |
| +1 — 170,994 × 169,994 | Relógio 3 (intencional) | Relógio 3 (intencional) |

`virada_sim`: aviso no c. 78, viradas nos c. 79 e 108, nada com OFF (sem regressão).

### Impacto nas 4 músicas
| Música | Abertura | Depois de ajustar o Tempo 1 |
|---|---|---|
| Nothing Ever Dies | 145,999 (reta), 12/8 c. 79–133, aviso c. 78 | reta, 12/8 e virada preservados (antes o Ajuste fino apagava) |
| When the Lights Are Down | 169,994 (antes 85 com BPM legado) | 169,994 por qualquer caminho |
| Creatures of the Night | Mapa Variável 121,39, sem deriva com 121 salvo (antes +191 ms/min) | batidas mantidas |
| Spring Yard Zone | 99,99 (sem mudança) | sem mudança |

### Testes
- `mapclock_test.cpp` (host): 0,5 BPM; ±1 troca; 85 não é o mapa.
- `StageV762Test`:
  - prioridade do mapa e o aviso;
  - Ajuste fino na grade reta mantém 12/8, BPM e lockMode e põe o Tempo 1 no ponto pedido.
<!-- FIM LITERAL CRONOGRAMA_V7_ESTUDIO.md@2e117a2 -->
