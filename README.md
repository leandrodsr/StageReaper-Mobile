# StageReaper-Mobile

App Android de palco e estudo (Kotlin/Jetpack Compose + motor C++ Oboe) para o Galaxy S25 e afins (`arm64-v8a`).

## Versões
- A versão fica em um só lugar: `stagereaper.versionName` em `gradle.properties`. O Gradle gera `versionName`,
  `versionCode` (maior×100 + menor) e `BuildConfig.VERSION_NAME`, que o Perfil ("Versão Instalada") e o botão
  "Verificar" usam.
- **X.0** (ex.: v7.0, v8.0) só para marcos finais testados e aprovados. Rodadas de correção e calibragem usam
  .1, .2, .3… (atual: **v7.0 — marco final**).
- Publicação: workflow **Publicar versão do app (Release)** (`release.yml`) gera a tag `V<versão>` com o APK
  do mesmo build. Versões X.0 exigem `marco_final`; Release já existente só é substituído com `sobrescrever`.

## Modelos e SoundFonts (0 MB no Git)
Tudo baixado sob demanda dos Releases do GitHub, com SHA-256 verificado:
`models-v1` (HTDemucs 4/6 stems), `models-v2` (Beat This!), `models-v3` (ADTOF — bateria, CC BY-NC-SA 4.0),
`models-v4` (PESTO — voz/melodia, LGPL-3.0), `models-v5` (MuScriptor small/medium/large — CC BY-NC 4.0),
`models-v6` (Transkun V2 — piano, MIT), `soundfonts-v1` (FluidR3 GM, GeneralUser GS), `soundfonts-v2` (MuseScore General — MIT, FatBoy 0.786 — CC BY-SA 3.0).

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
- Próximos passos: ver **v7.1 — em planejamento** abaixo.

## v7.1 — em planejamento (auditoria concluída, código ainda não alterado)
Plano completo, com arquivo/linha da auditoria, critérios de aceite e descartes, em `CRONOGRAMA_V7_ESTUDIO.md`
("FASE v7.1"). Cada frente só começa após aprovação.

1. **Blindagem estrita de motores (prioridade #1).** Na V7.0 o HPSS rodava em toda guitarra/teclado isolados antes de
   olhar o motor escolhido (`StudioTranscriber.kt:526–533`, resultado sem uso), e a **Cifra** chamava o Basic Pitch nos
   stems de guitarra + baixo (`:661`) sem aparecer no "Motor por pista" (`StudioTranscribePanel.kt:414` esconde pistas
   de 1 motor) — as "2 faixas" do relatório. A v7.1 executa só um plano (`TxPlan`) montado do "Motor por pista",
   põe a Cifra no seletor, roda o PESTO só como fallback **depois** do MuScriptor e registra todo fallback no topo do
   relatório. Os cartões de pacote mostram `Instalado` + `Apagar` (sem ✓); o ✓ fica só na seleção. `TxPlanTest` no CI.
2. **Atualizador sem conflito de assinatura.** Chave fixa nos Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`,
   `KEY_ALIAS`, `KEY_PASSWORD`) no `build.yml`/`release.yml`, conferência do certificado no CI, instalação por
   `PackageInstaller.Session` com validação do APK (SHA-256, pacote, versão, certificado) e parada segura do Oboe.
   **A V7.0 usou chave temporária: a V7.1 exige uma última instalação manual** (Backup .ZIP → desinstalar → instalar →
   restaurar); dali em diante, atualização por dentro do app.
3. **Gravação `Áudio Puro` (padrão, bypass total) × `Áudio Mixado`** (EQ 3 bandas + Reverb/Sala + Limiter −1 dB só no
   WAV/vídeo, nada volta ao fone).
4. **Setup genérico + "Meu Equipamento / Setup" no Perfil** (sem marcas fixas na UI, nome real da interface USB,
   migração dos presets e no backup).
5. **Layout universal** (Compact/Medium/Expanded, safe areas, retrato e paisagem, tela por tela com prints).
6. **Áudio:** Recalibrar BPM / Tempo 1 com os stems em cache (JNI nova, `.beatmap` v5) e re-scan de solo só nos
   compassos marcados (Guitarra + Outros).
