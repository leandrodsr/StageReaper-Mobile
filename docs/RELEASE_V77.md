# StageReaper V7.7 — Release notes

> **Status:** série v7.7 (v7.7 → v7.7.4b) **validada no Galaxy S25** e fechada em 24/12/2026.
> **Código:** branch `claude/v7.7-ui-polish` @ `fc03ceb`, merge na `main` em `5724cd1` (árvore idêntica a `fc03ceb`).
> **Build validado:** CI Run `51641763970` · artefato `StageReaper-S25-APK` **`17790179953`** · `versionName` 7.7.
> **Release no GitHub:** *pendente* — a sessão do Claude não tem permissão para criar tag/Release
> (veja "Publicação" no fim). Estas notas são o texto a colar no Release `V7.7`.
>
> **Correção (25/12/2026):** a [Release V7.7](https://github.com/leandrodsr/StageReaper-Mobile/releases/tag/V7.7) **foi
> publicada em 24/12/2026** pelo `release.yml` (Run `51653137963`), com a tag `V7.7` em `2e117a2`, e não em `5724cd1`. O
> `2e117a2` só acrescenta documentação ao merge. O texto acima e a seção "Publicação" ficam como registro do momento.

---

## Destaques

- **Cockpit:** onda da faixa redesenhada (barras finas, média das 3 bandas, **azul/ciano**), botão **`|◄` voltar ao
  início** na linha do título, botão de Ajustes discreto e BPM exibido sem "0,02" de ruído.
- **`|◄` unificado** em todos os players (Cockpit, mini player, Estúdio, Gravar e Vídeo), com a mesma regra:
  tocando, volta a 0:00 / c. 1 e continua; parado, só posiciona; **nada acontece durante a contagem (pré-roll)**.
- **Mini player do Palco** redesenhado (Letra · Loops · Mapa · VS): título em destaque, `170 BPM • c. 55/155`,
  barra fina tocável e botões redondos `|◄` · `CLICK` · `▶/❚❚`.
- **Setlist compacto:** cabeçalho de 1 linha, busca de 42 dp, cards de 64–70 dp e o **bloco do Spotify aberto por
  padrão** (recolhe pela seta, sem botão Ocultar), com o seletor **`Só sel. | Prévia | App`**.
- **Afinador** simétrico em pé e deitado (Cromático/Cordas e Bateria), sem cortes no S25.
- **Estúdio:** barra do instrumento limpa (nome inteiro + selo de stems + ▼), A · Stem | B · Synth só com stems,
  coluna deitada de 276 dp, "Carregando partitura..." e a partitura reaproveitada ao voltar à aba.
- **Tela de bloqueio / relógio:** MediaSession limpa (`StageMediaSessionHelper`) com `|◄`, `▶/❚❚`, `►|`,
  **Click** e **Parar**.
- **Diagnóstico:** telemetria `MetronomePerf` (engasgos do Click) e `AlphaTabPerf` (carga da partitura) no logcat.

## Mudanças por rodada

### v7.7 (UI)
- Botão de Ajustes do Cockpit discreto (#141F24 / borda #263840, 32 dp) com bolinha de estado
  (âmbar = VS/Click mudo ou Click dividindo canal com o VS; menta = L/R dividido; ciano = só velocidade).
- `formatBpmDisplay`: até ±0,02 de um inteiro, a tela mostra o inteiro (anel, mini barra e cartões do VS).
- Onda do Cockpit redesenhada (24–60 barras arredondadas, normalização p10/p95).
- Estúdio com faixa própria do título (título — artista + ⋮) em retrato e paisagem.
- Referência do Spotify sai do Palco > VS e vai para o Setlist.

### v7.7.1 (correções urgentes)
- **Crash** `Can't represent a size of 1610612736 in Constraints` (pílula do Estúdio em retrato pedia
  `Int.MAX_VALUE / 4` dp) → teto `safeWidthDp` de 4000 dp.
- Onda: nível pela **média** das bandas (o máximo saturava e virava pontinhos), silhueta neutra sem dados.
- Setlist: tocar a música faz a seleção universal **sem sair do Setlist**; logo do Spotify desenhado.
- Mapa: "Escaneando mapa… XX%" com a etapa (ADTOF / Beat This! / encaixe).
- Biblioteca de VS: lápis e lixeira (com confirmação e aviso das músicas vinculadas).

### v7.7.2
- Estúdio deitado: Tempo & Loop numa linha, Tom | Sincronia com as duas linhas inteiras.
- Mapa: a % fica logo abaixo de "MAPA DO VS"; durante o escaneamento aparece "Grade anterior · atualizando…" e a
  faixa global não cobre o Mapa.
- Palco > VS: tocar no card abre o Cockpit (confirma só se outro VS estiver tocando).
- Setlist: seletor `Só sel. | Prévia | App` (Prévia = mini player na faixa; App = Spotify externo só com link de
  faixa). A chave antiga ligada migra para App.

### v7.7.3
- Onda de volta ao **azul/ciano** (tocado #0C7F99 → #00E5FF, futuro #263740, agulha branca 2 dp com halo ciano).
  O degradê verde/âmbar/vermelho da v7.7.2 foi descartado (carregado demais no S25).
- `|◄` com contrato único `TransportRestart.restartFromStart` + **trava no pré-roll** (`e414200`).
- Mini player redesenhado; Setlist compacto.
- **Correção `4086cb5`** (`SpotifyEmbedPlayer`): a prévia só recarrega quando o embed muda (antes comparava com
  `webView.url`, que o Spotify reescreve) e só recebe a permissão de mídia protegida (antes concedia tudo, até
  microfone/câmera).
- Estúdio: barra do instrumento no visual do Click R; ▼ sempre que houver escolha (sumia deitado porque quem chamava
  não pedia a seta).
- alphaTab: logs `AlphaTabPerf` (`createWebView` = criação da `AlphaTabView` nativa, `alphaTabReady`,
  `soundFontLoaded`, `renderFinished`, `scoreParsed`), "Carregando partitura..." e cache de 1 partitura (liberado em
  `onTrimMemory ≥ UI_HIDDEN`).

### v7.7.4
- Setlist: card do Spotify **aberto por padrão**, sem Ocultar, como 1º item da mesma rolagem da lista.
- Afinador: grade simétrica `Cromático | Drop D` + 3 × 2 cordas (e 3 × 2 na Bateria), toggle sempre visível,
  orçamento de altura (retrato 533/542 dp, paisagem 250/256 dp).
- Telemetria `MetronomePerf` (a cada 2 s, só com o Click tocando): xruns, burst, buffer, sharing/perf, taxa, API,
  rota de saída e tempo médio/máximo do callback (µs, por atômicos — sem log no callback).
- **MediaSession** em `StageMediaSessionHelper.kt` (fora do `StageReaperApp`): TITLE só com a música,
  ARTIST `170 BPM • Pronto`, DURATION real com seek; `|◄` = `restartFromStart` (nada no pré-roll), `▶/❚❚`,
  `►|` = próxima música **parada**, ações próprias **Click** e **Parar**; ícone pequeno vetorial monocromático;
  publica só quando algo muda.

### v7.7.4b
- Afinador deitado: o modo compacto segue a decisão **real** do painel em duas colunas (`LocalPaneTwoColumns` +
  `StageLayout.adaptiveTwoPane`). Antes, `StageMixerToolsScreen.kt:631` usava a estimativa ≥ 600 dp, que no S25
  dava falso: nota, cents e Hz ficavam empilhados.
- Arco compacto só com `-50 / -25 / 0 / +25 / +50`, fonte e recuo pelo raio real (sem colisão nem raspar nos traços).
- Toggle com rótulo que cabe (`Cromático / Cordas` → `Crom./Cordas` → `Cordas`).

## Dex-guard no fechamento

| Método | Agora | Teto de trabalho | `tools/ci/dex_baseline.txt` |
|---|---|---|---|
| StudioTranscribeDialog$3$1 | 129/7948 (intocado) | 129/7948 | 130/7954 |
| StageReaperApp | 239/15102 | 241/15173 | 241/15185 |
| PalcoTab | 146/2955 | 157/3131 | 157/4670 |
| VideoTabScreen | 171/9713 | 171/9713 | 171/9713 |
| StudioTranscriber$run$2 | 73/11762 | 73/11762 | 86/12586 |
| Dívida conhecida | 27/27 | 27/27 | — |

Nenhum teto foi aumentado na série. Todo método fora da dívida: ≤ 120 registradores / 3500 instruções.

## Testes

- **406** testes JVM e **14** testes nativos verdes. Simulador do motor e estresse com ASan/TSan verdes na v7.7.4,
  depois da telemetria no `AudioEngine`.
- Arquivos novos da série: `StageV77UiTest`, `StageV771FixTest`, `StageV772UiTest`, `StageV773UiTest`,
  `StageV774Test`, `StageV774bTest`.

## Limitações conhecidas

> **Nota (25/12/2026):** o destino de cada item abaixo está decidido no `CRONOGRAMA_V7_ESTUDIO.md`. O A/B do `onnxruntime`
> passou a ser `1.22.0` vs `1.23.2`. O Afinador deitado foi conferido pelo usuário no S25.

- *A Vila* no perfil **Personalizado**: **pendente não-bloqueante** — teste físico adiado por calor ambiente
  (~38 °C). Validar em dia mais fresco e **obrigatoriamente antes do teste A/B do `onnxruntime` na v7.8**.
- O botão **Click** da tela de bloqueio liga/desliga só o Click no motor (não passa pelo Sync Link como o botão
  do app).
- `►|` segue a ordem da banda (`band.songs`), não a ordem filtrada ou buscada da tela.
- Logs `MetronomePerf` / `AlphaTabPerf` do S25 ainda não coletados (diagnóstico dos engasgos do Click pendente).
- O loop de status de 40 ms (`MainActivity.kt:2101`) segue ativo em segundo plano (correção prevista na v7.8).

## Publicação

> **Correção (25/12/2026): nada disto está mais pendente.** Tag e Release `V7.7` publicadas em 24/12/2026 (veja o topo).
> **Não rode os comandos abaixo:** a tag `V7.7` já existe em `2e117a2`, e a `V7.5` não terá tag retroativa. Ela fica
> registrada como "concluída, sem Release própria". O restante é o texto original.

- Merge na `main`: **feito** (`5724cd1`).
- Tags `V7.5` (em `8054799`) e `V7.7` (em `5724cd1`): **não publicadas** — `git push` de tags devolveu HTTP 403 e a
  API de refs/releases está bloqueada para esta sessão.
- Release `V7.7` com APK: **não criado** — criar Release é proibido para esta sessão, e o disparo do workflow
  `release.yml` foi bloqueado pelo modo automático. Nenhum upload foi feito.
- Para publicar (no seu computador), na ordem:
  1. `git fetch origin && git tag -a V7.5 8054799 -m "V7.5" && git tag -a V7.7 5724cd1 -m "V7.7" && git push origin V7.5 V7.7`
  2. Actions → **Publicar versão do app (Release)** → *Run workflow* na `main` (sem marcar opções). Como a tag `V7.7`
     já existe, o `gh release create` usa essa tag e anexa o APK assinado.
  3. Editar o Release `V7.7` e colar estas notas.
