# CRONOGRAMA V7 — STAGEREAPER

## SEMÁFORO ATUAL (02/01/2027)
- **Commit da `main`:** `9218eed` (merge do #45, só docs; PRs #22 a #45 na `main`; `build.yml` Run `53060285514` verde, 576 testes JVM e
  17 nativos).
- **Release pública:** ✅ Validado S25: **V7.8.1**, publicada em 31/12/2026 (tag em `35c95ef`, `versionCode` 70801, `release.yml` Run
  `52983179432`). APK de 64.763.940 bytes, SHA-256 `127a34c6ab6279e755d6d2002fbba2e6bdf2129064e00ed377f6f795eb7c8aac`.
  A V7.8 (`fda4053`) e a V7.7 (`2e117a2`) continuam publicadas como fallback.
- **Última etapa fechada:** ✅ Validado S25: Passo 8 (`7.8b-4`), #43 (merge `7b2ed89`) e #44 (merge `2e4dabc`), com o APK
  `18352544258`. Ainda sem Release: a versão continua 7.8.1 (70801).
- **Fórmula do `versionCode`:** maior × 10000 + menor × 100 + patch, com `X.Y` valendo patch 0 (7.9 = 70900). Até a V7.8 era
  maior × 100 + menor (708).
- **Bloqueio físico (só no S25):** ⏳ reteste a frio de *A Vila*. Trava só o Passo 7 (`7.8b-3`, ONNX).
- **`LatencyTuner`:** ⏳ Bloqueado por falta do log bruto do `MetronomePerf`, agora a coletar com o Oboe 1.9.3. Só auditado, nenhuma constante mudou:
  [`docs/AUDIT_LATENCIA_V78B2.md`](docs/AUDIT_LATENCIA_V78B2.md) diz o que coletar.
- **Portão atual:** 🧪 Em PR (aguarda S25): `v7.8c-ui`, polimento de paisagem, câmera e alinhamentos, PR #46, branch
  `claude/v7.8c-ui`. O Leandro testou a 2ª rodada em 02/01 (APK `18471722969`) e pediu a 3ª: Gravar e Vídeo no estilo da câmera do
  S25, Mixer sem cortes e 2 pautas no Estúdio deitado. Ela está em `f93cac5`, `build.yml` Run `53321448189` verde (631 testes JVM,
  17 nativos, 16 KB 6/6), APK `18476300314`. O merge espera o teste final no S25 e o aval. O que mudou está nos Blocos 11 a 13 de
  [`docs/VALIDACOES_V7_8.md`](docs/VALIDACOES_V7_8.md).
- **Planejados depois:** Passo 10 (`7.9`) e o preparo para o Google Play.
- **Plataforma:** `compileSdk` e `targetSdk 36`; 6/6 libs em 16 KB, sem ressalva; Oboe 1.9.3; alphaTab 1.8.4 com
  `alphaSkia-android` 3.5.147; `onnxruntime` 1.22.0; vídeo só com Camera2.
- **Bugs P0/P1 abertos:** 🧪 Em PR (aguarda S25): o P0 do Mixer (rolar a tela mudava o volume; o Click foi de 50% a 95%) e os P1 da auditoria
  estão corrigidos no #46, sem confirmação no aparelho. Seguem contando como abertos até lá. Detalhes no último bloco de [`docs/VALIDACOES_V7_8.md`](docs/VALIDACOES_V7_8.md).

### Status usados aqui (só estes 4)
| Status | Quando usar |
|---|---|
| ✅ Validado S25 | **Só** o que o Leandro confirmou no aparelho. Nunca marcar sozinho |
| 🧪 Em PR (aguarda S25) | Entregue com CI verde, ainda sem confirmação no aparelho. Continua assim depois do merge, até ele confirmar |
| 🔧 Bug/ajuste aberto | Problema conhecido ou trabalho em andamento |
| ⏳ Bloqueado | Depende de coleta física, de aval ou do portão anterior |

---

> **Versão atual:** **V7.8.1**, publicada em 31/12/2026 e validada no Galaxy S25. Fallback: V7.8 (29/12/2026) e V7.7 (24/12/2026).
> **Próxima etapa:** polimento de paisagem/UI (`v7.8c-ui`). O Passo 7 segue ⏳ Bloqueado.
> **Revisado em:** 31/12/2026 (Passo 8 fechado; `main` em `2e4dabc`).
> **Histórico completo** (etapas, bancadas, medições, descartes): `docs/HISTORICO_V7_0_A_V7_6.md`.

---

## VERSÕES CONCLUÍDAS (TABELA OFICIAL)

Datas no horário de Brasília. Tag e Release conferidas no GitHub em 31/12/2026.

| Versão | Commit | Data | Situação | O que entrou |
|---|---|---|---|---|
| V7.0 | `d17c8e8` | 07/12/2026 | Tag e Release | Marco final do Estúdio offline |
| V7.1 | `b752f00` | 08/12/2026 | Tag e Release | Blindagem de motores, atualizador, captura mixada, setup genérico |
| V7.2 | `373fe02` | 08/12/2026 | Tag e Release | Estúdio de estudo: mixer de stems, ferramentas, layout universal |
| V7.3 | `0d0c3aa` | 12/12/2026 | Tag e Release | Polimento do Estúdio, sincronia A/V do MP4, voz e pistas |
| V7.4 | `f823bbf` | 15/12/2026 | Tag e Release | Transcrição calibrada e grade única (PR #20, rodadas internas v7.5 a v7.6.8) |
| V7.5 | `8054799` | 21/12/2026 | **Concluída, sem Release própria** | Palco em Cockpit, cadastro universal, medidor de pico, pratos do ADTOF |
| V7.6 | — | — | **Nunca foi versão pública** | Só rodadas internas v7.6 a v7.6.8, publicadas na V7.4 |
| V7.7 | `2e117a2` | 24/12/2026 | Tag e Release (Run `51653137963`) | Polimento de UI, `\|◄` unificado, MediaSession, telemetria |
| V7.8 | tag `V7.8` | 29/12/2026 | Tag e Release | Transporte fora da UI, Setlist e Mixer de palco, Cifra e Partitura novas, Gravar sem rolagem, editor de compasso, PDF e TalkBack |
| V7.8.1 | `35c95ef` | 31/12/2026 | Tag e Release (Run `52983179432`) | Passo 6: fim natural, `Carregar próxima`, Fade ao pausar; `versionCode` com patch |

- **Duas "7.5" diferentes:** a `v7.5` minúscula (13/12, com v7.5.1 e v7.5.2) é rodada interna do PR #20 e saiu na V7.4. A
  `V7.5` maiúscula é o Palco em Cockpit; chegou ao público dentro da V7.7. **Não terá tag retroativa.**
- **V7.7:** código validado no S25 em `fc03ceb` (Run `51641763970`, APK `17790179953`), merge em `5724cd1` e tag em
  `2e117a2`, que só acrescenta documentação. Notas em `docs/RELEASE_V77.md`, auditoria em `docs/AUDIT_V77.md`.
- **V7.8.1:** ponto de retorno antes do Passo 8. Mesmo código de app validado no Passo 6; notas em `docs/RELEASE_V781.md`.

---

## PENDÊNCIAS VIVAS

### Coletas e testes no S25 (fazer ainda na V7.7, como base de comparação)
- [x] *A Vila* no perfil **Personalizado**: coleta base feita em 28/12/2026 (números logo abaixo). O A/B da `1.23.2`
  (passo 7) exige **aval separado** e reteste com o **aparelho frio**, no mesmo perfil.
- [ ] Log `MetronomePerf` (Click no alto-falante e no Bluetooth `WZ-BT5.0`) e log `AlphaTabPerf` (entrar no Estúdio duas
  vezes): ok no uso do S25, mas log bruto ainda não anexado ao repo para calibrar constantes no `LatencyTuner` (passo 6).
- [ ] ⏳ Reteste a frio de *A Vila*, em Personalizado: bloqueia só o Passo 7 (`7.8b-3`, ONNX).
- [ ] 🔧 Pendências visuais de paisagem/UI achadas no teste do Passo 8: lista completa no Bloco 10 de `docs/VALIDACOES_V7_8.md`.
- [x] Rolagem do Setlist com o Spotify em **Prévia**, testada no S25: ao rolar a lista, o mini player fica lá em cima e
  some da tela; é preciso rolar de volta para ver ou pausar. O tamanho do card está bom. Apareceu também um corte à
  esquerda no título (`nger Zone - From "Top Gun"`). Correção na 7.8d-1 (passo 4).

#### Coleta base: *A Vila* na V7.7 (28/12/2026 15:54, Personalizado, `onnxruntime` 1.22.0)
| Medida | Valor |
|---|---|
| Tempo total | 1566 s (26m06s) |
| HTDemucs | 385 s |
| MuScriptor medium | 1119,3 s: decode 930,3 s, 22688 tokens, 41,0 ms/token; prefill 113,2 s; mel 6,3 s; 2 reaberturas lm em 2,2 s |
| MuScriptor, memória | pesos 308 MB; KV pico 211 MB |
| Térmico | Sustentado; bateria até 44,8 °C; headroom máx. 1,00; 2 descidas de 5 para 4 threads (4 blocos em 5, 58 em 4) |
| RAM livre | 1,74 GB (mín. 1,25 GB); aviso de MuScriptor small ausente |
| Diag bloco 0 s | mel crc32 `9b39f34c` (256512 valores, média -0,5918, pico 3,4603) |
| RMVPE Pro | 43,7 s (351 notas) |
| Basic Pitch | 6,9 s |
| ADTOF | 4,8 s (1680 golpes, 55 crash, 3 ride, 0/58 descartados) |
| Pistas finais | Guitarra Overdrive 5114; Baixo 913; Bateria 1680; Voz (melodia) 328; Outros 2293 |
| Cifra | 8320 notas finais, 10 acordes, 86 trocas |
| Grade | 140,0 BPM, 4/4, 181 compassos (1 anacruse) |

### Pacote v7.8 na `main` (PRs #22 a #35): validado no S25
O Leandro confirmou em 29/12/2026, com o APK `18161008445`, os 8 itens do roteiro da v7.8e e os testes finos que faltavam.

| PR | Etapa | Merge | Status |
|---|---|---|---|
| #22 | 7.8a-1 | `33ea11f` (28/12/2026) | ✅ Validado S25 |
| #23 | 7.8a-2 | `a9f5e63` (29/12/2026) | ✅ Validado S25 |
| #24 | 7.8a-3 | `1441945` (29/12/2026) | ✅ Validado S25 |
| #25 | 7.8a-4 | `09ab756` (29/12/2026) | ✅ Validado S25 |
| #26 | 7.8b-1 e 7.8.5-1 | `541d1c4` (29/12/2026) | ✅ Validado S25 |
| #27 | Hotfixes e docs | `8d8005d` (29/12/2026) | ✅ Validado S25 |
| #28 | 7.8c | `fd6459b` (29/12/2026) | ✅ Validado S25 |
| #29 | 7.8d-1 | `d77f19a` (29/12/2026) | ✅ Validado S25 |
| #30 | 7.8.5-2 | `9d2d69c` (29/12/2026) | ✅ Validado S25 |
| #31 | 7.9 (PDF e TalkBack) | `65056f0` (29/12/2026) | ✅ Validado S25 |
| #32 | v7.8e, docs | `769fa10` (29/12/2026) | ✅ Validado S25 |
| #33 | v7.8e, Palco, Mixer e Setlist | `5fe80ad` (29/12/2026) | ✅ Validado S25 |
| #34 | v7.8e, Cifra e Partitura | `e7e2d42` (29/12/2026) | ✅ Validado S25 |
| #35 | v7.8e, Gravar e fechamento | `33b210d` (29/12/2026) | ✅ Validado S25 |

Medidas do CI: `main` em `541d1c4` verde (Run `52516108518`, 447 testes JVM e 14 nativos). O APK debug caiu de 96,3 MB (#24) para
**64,0 MB e 19.209 classes DEX** (#25, Run `52516082889`); com o #26 são 64,1 MB e 19.260 classes. Dex-guard em `541d1c4`:
`VideoTabScreen` 85/4241, `StageReaperApp` 136/8033, `PalcoTab` 146/2955, `StudioTranscribeDialog$3$1` 129/7948,
`StudioTranscriber$run$2` 73/11762, dívida 25/27.

### Passo 6 na `main` (PRs #37 a #39): validado no S25
O Leandro confirmou em 30/12/2026, com os APKs `18207305029` (7 itens do roteiro) e `18275775561` (chave de fade).

| PR | Etapa | Merge | Status |
|---|---|---|---|
| #37 | 7.8b-2, fim natural e Click | `6f1fcc5` (30/12/2026) | ✅ Validado S25 |
| #38 | 7.8b-2, Fade ao pausar | `477591a` (30/12/2026) | ✅ Validado S25 |
| #39 | 7.8b-2, auditoria de latência e docs | `04e75b1` (30/12/2026) | ✅ Validado S25 |

Publicado na V7.8.1 (PR #41, merge `35c95ef`, 31/12/2026).

### Passo 8 na `main` (PRs #43 e #44): validado no S25
O Leandro confirmou em 31/12/2026, com o APK `18352544258`.

| PR | Etapa | Merge | Status |
|---|---|---|---|
| #43 | 7.8b-4, páginas de 16 KB | `7b2ed89` (31/12/2026) | ✅ Validado S25 |
| #44 | 7.8b-4, `compileSdk` e `targetSdk 36` | `2e4dabc` (31/12/2026) | ✅ Validado S25 |

Na `main`, ainda sem Release.

### Decisão futura
- [ ] **AudioFocus:** o app não pede foco de áudio em nenhum ponto. Fora da v7.8a-1. Diretriz inicial: no palco,
  notificação ou alerta de outro app **não pode pausar nem abaixar o VS automaticamente**.

### Transcrição (sem caso reproduzível registrado)
- [ ] Trocas de acorde **83 vs 82** e faixa **8–16 kHz** de *Abandoned*: retomar só com aval para mexer na transcrição.

### Checklists antigos
- [ ] Os critérios de aceite da v7.1 e as abas da v7.3 ficaram com caixas abertas no histórico, embora as versões tenham
  saído. Não foram marcados como feitos: conferir item a item se algum voltar a importar.

---

## DECISÕES APROVADAS EM 25/12/2026

1. **Click na tela de bloqueio com Sync Link ligado:** não para o VS durante a música. Toque no bloqueio não pode ser
   destrutivo no show.
2. **`►|` na tela de bloqueio:** segue o filtro do Setlist só com busca ativa; sem busca, segue `band.songs`.
3. **v7.8a-1:** só `StageTransportPoller` + MediaSession fora do Compose. Sem C++, sem visual novo, sem `►|` nem Click.
4. **`|◄`:** mantém o contrato único da V7.7 (só volta ao início, travado no pré-roll). Sem duplo sentido por enquanto.
5. **`onnxruntime` 1.32.0 fica de fora.** O A/B inicial é `1.22.0` vs `1.23.2`, depois de *A Vila* em Personalizado.

## DECISÕES APROVADAS EM 30/12/2026

1. **2º toque durante o fade:** retoma a música em ~0,15 s, sem contagem. Substitui a nota de 25/12 ("2º toque corta na hora").
   **Parar** na tela de bloqueio continua cortando na hora.
2. **Fade ao pausar configurável:** `0 s | 0,5 s | 1 s | 2 s`, padrão `0,5 s`, dentro de **Ajustes** no Palco (uma linha para o Palco,
   outra para o Estúdio) e por música em **♪ Música**. Precedência: música, modo, `0,5 s`. `0 s` usa micro-rampa anti-estalo.
3. **Pausar gravando:** o fade também entra na gravação.
4. **Documentos vivos em 2 tempos** (`CLAUDE.md`, 2.2): só semáforo e diário enquanto o PR aguarda o S25; todos eles depois do
   alvará e do merge.

---

## ROADMAP (ORDEM 0 → 10)

Uma etapa por vez, sem misturar arquivos. Passos marcados com **aval** só começam com autorização explícita na rodada.

| Ordem | Etapa | Entrega | C++ ou IA? |
|---|---|---|---|
| 0 | Docs | Limpeza dos `.md` | Não |
| 1 | 7.8a | Poller e MediaSession; Click e `►\|` do bloqueio; fatiamento; ícones | Não |
| 2 | 7.8b-1 | Aviso de Bluetooth; `ensureRuntime` / `ensureSoundFont` | Não |
| 3 | 7.8c | Testes de altura, modo show, ajustes por música, grade de faders | Não |
| 4 | 7.8d-1 | Setlist, Undo, `Parar \| Carregar próxima`, pílulas de seção | Não |
| 5 | 7.8.5-1 | Restaurar Original da IA, capo, tom salvo | Não |
| 6 | 7.8b-2 | `LatencyTuner`, fade configurável ao pausar, evento de fim da música | **C++, aval** |
| 7 | 7.8b-3 | A/B do `onnxruntime` | **IA, aval** |
| 8 | 7.8b-4 | Páginas de 16 KB; `targetSdk 36` | 16 KB: **build nativo, aval** |
| 8.1 | v7.8c-ui | Polimento de paisagem/UI | Não |
| 9 | 7.8.5-2 | Grid tool; copiar/colar compasso | Não |
| 10 | 7.9 | ZIP de stems, PDF, pedal, mix do Palco, XR12, Amazfit, mixdown; ideia futura: fade automático por marcador | Não |

### Passo 1 — 7.8a (fundação)
- [x] **7.8a-1 — concluída e validada no S25** (PR #22, merge `33ea11f` em 28/12/2026, Run `52366805839`; dex-guard:
  `StageReaperApp` 227/13939): `StageTransportPoller` independente da UI e MediaSession fora do Compose (`MainActivity.kt:2102` e
  `:1923`). Cadência por estado: 25 Hz tocando e visível, ~4 Hz parado, 2–4 Hz em segundo plano tocando, zero sem nada
  ativo. `repeatOnLifecycle(STARTED)` sozinho **não serve**: congelaria a tela de bloqueio. Preservar o
  `AutoSyncSourceGuard`, a contagem e o fim da faixa com a tela apagada.
- [x] **7.8a-2 — na `main`** (PR #23, merge `a9f5e63`; ✅ Validado S25):
  - Click da tela de bloqueio pela regra do botão do app, sem parar o VS durante a música (decisão 1);
  - `►|` da tela de bloqueio pelo filtro do Setlist, só com busca ativa (decisão 2);
  - leitor do manual embutido alinhado ao `MANUAL_STAGEREAPER.md`;
  - remoção de `CapsuleSpec.MINI_FIRE_MIN_DP` e de imports sem uso;
  - wakelock renovado tocando ou gravando e solto parado (antes: 6 h fixas);
  - `StageTransportPoller` parado antes de o atualizador encerrar o serviço;
  - 3 tentativas no download do Basic Pitch durante o build.
- [x] **7.8a-3 — na `main`** (PR #24, merge `1441945`; ✅ Validado S25), fatiamento do dex-guard: `VideoTabScreen` (era folga zero) e `StageReaperApp` com o estado em
  objetos únicos (`VideoTabState`, `StageAppUi`, `StageBandUi`); `SongEditorDialog`, `BandsManagerDialog`, `GravarTab` e o
  visor da cabine em helpers. Sem mudança visual nem de comportamento, `dex_baseline.txt` intacto.
  `StudioTranscriber$run$2` só junto com mudança de motor.
- [x] **7.8a-4 — na `main`** (PR #25, merge `09ab756`; ✅ Validado S25), ícones locais: `material-icons-extended` fora do Gradle. Dos 51 ícones usados, 17 já são do
  `material-icons-core` e 34 viraram vetores em `StageIcons.kt`, com os mesmos traços e nomes. No APK V7.7 a biblioteca pesava
  ~11,4 mil das ~30,2 mil classes. Ícone novo: usar o core ou acrescentar em `StageIcons.kt`.

- [x] **Hotfixes da v7.8** — ✅ Validado S25, na `main` (PR #27, merge `8d8005d`), os 4 bugs que o pacote #23 a #26 só reportou:
  - ligar o Click na tela com Sync Link ligado e o VS tocando só religa o Click, sem refazer a contagem nem recomeçar o VS;
  - apagar a partitura mantém `cifra_sync.json` quando a cifra fica;
  - `score.meta.json` gravado em fila única: toques rápidos não gravam fora de ordem, e uma edição de nota em andamento não
    desfaz um ajuste de sincronia;
  - a saída Bluetooth aparece como "Saída Bluetooth", não mais "Alto-falante".

### Passo 2 — 7.8b-1 (sem C++)
✅ Validado S25, na `main` (PR #26, merge `541d1c4`):
- [x] Aviso "Saída Bluetooth: atraso alto" no Palco, pela rota do stream de saída (`PalcoBluetoothNotice.kt`). Sem laço de
  leitura: consulta só quando um aparelho entra ou sai e quando o som começa ou para. Um toque dispensa.
- [x] `ensureRuntime()` e `ensureSoundFont()` separados, com trava própria e contador de geração
  (`StudioSoundFontSession.kt`). O fallback para a SONiVOX vale só para a sessão: não apaga a SoundFont personalizada nem
  troca a escolha salva. Apagar um pacote em uso também deixou de levar junto o `.sf2` importado.

### Passo 3 — 7.8c (visual de palco)
✅ Validado S25, na `main` (PR #28, merge `fd6459b`). Ajustes no portão v7.8e:
- [x] Modo show (trava nos botões destrutivos), animações só de GPU e testes de orçamento de altura nas telas que faltam.
- [x] `StageTrackColors` e `StageSongSettingsSheet` (`Efetivo × Original`, `↺`, Tap, Count-in), com campos opcionais por
  música.
- [x] `StageBlockFaderGrid` (`Blocos | Lista`), sem misturar stems do Estúdio com o mixer do Palco.
- [x] **Desfazer no reset do mixer.**
- [x] **Checklist "Pronto para o show":** arquivos presentes, mapa confiável, espaço, bateria, Bluetooth e notificações.

### Passo 4 — 7.8d-1 (Setlist e transporte)
✅ Validado S25, na `main` (PR #29, merge `d77f19a`). Ajustes no portão v7.8e:
- [x] Duração total, "X de Y prontas" (só leitura do vínculo manual), seção atual no card, Undo e modal de adicionar que
  fica aberto.
- [x] `Ao terminar`: `Parar | Carregar próxima`, com `Parar` de padrão. Só a preferência e o contrato; o disparo
  automático foi ligado no Passo 6 (PR 1).
- [x] Pílulas de seção só em pé e no Cockpit (o mini player deitado não tem espaço), `c. XX.X` e **"Próxima seção em N
  compassos"**.
- [x] **Nota curta por música** na setlist.
- [x] **Prévia do Spotify sempre à mão:** barra fixa compacta de 1 linha ou botão de retorno rápido, só com prévia ativa, sem
  fixar o card inteiro. O player saiu do item da lista, então rolar não o destrói; a barra tem `↑ Player` e `Abrir`, sem ▶/⏸
  (o embed é de outra origem).

### Passo 5 — 7.8.5-1 (Estúdio)
✅ Validado S25, na `main` (PR #26, merge `541d1c4`):
- [x] **Restaurar original da IA** no menu ⋯ do Estúdio, com confirmação. Lê o `source.gp` e grava em `score.gp`; o original
  não é tocado e o Desfazer traz as edições de volta.
- [x] Capo e tom da cifra salvos por música em `studio/<id>/cifra_tom.json` (arquivo opcional, entra no backup), com a linha
  `Original × Tom · Capo`. A transposição do áudio (`−6…+6`) continua só da sessão.
- [x] Dica "Stem de piano vazio…" uma vez por relatório.

### Portão v7.8e — estabilização antes da Release V7.8
✅ Validado S25 em 29/12/2026 (APK `18161008445`) e na `main` em `33b210d`, com merges na ordem #32 → #33 → #34 → #35. Nada de
C++, IA ou item novo da 7.9.
- [x] **PR 1 (#32):** semáforo, diário de validações e docs em sincronia.
- [x] **PR 2 (#33):** Click que não parava com o VS; aviso de VS avulso; Mixer, Setlist, ♪ Música e ✓ Show.
- [x] **PR 3 (#34):** Cifra sem corte e com barra fina; Pauta/TAB, rolagem em linha e tamanho; compasso único; copiar nota e
  compasso à vista.
- [x] **PR 4 (#35):** aba Gravar sem rolagem, lista compacta, nome editável; fechamento documental.

### Passo 6 — 7.8b-2 (**aval para C++**, um PR por item)
✅ Validado S25 em 30/12/2026 e na `main` em `04e75b1`. Fica aberto só o `LatencyTuner`.
- [x] ✅ Validado S25 — **PR 1 (#37, merge `6f1fcc5`)**: evento de fim natural no motor, lido uma vez por fim; o Click segue vivo quando o
  Sync Link está desligado; `Ao terminar: Carregar próxima` passa a funcionar (a próxima entra parada em 0:00).
- [x] ✅ Validado S25 — **PR 2 (#38, merge `477591a`)**: fade configurável só do VS ao pausar (`0 s | 0,5 s | 1 s |
  2 s`, padrão `0,5 s`, em **Ajustes** no Palco por modo e por música), com rampa própria no callback, sem tocar no volume do
  usuário, restaurada também na contagem e no pré-roll. Play no meio do fade retoma; **Parar** continua seco. Pausar gravando
  leva o fade para a gravação. Validado com o APK `18275775561`.
- [x] ✅ Validado S25 — **PR 3 (#39, merge `04e75b1`)**: auditoria da latência e docs, sem mudança de código.
- [ ] ⏳ `LatencyTuner` (hoje buffer fixo em `AudioEngine.cpp`, `openOutputStream`): teto de 4 bursts, travado em 2 com
  monitoração, com a latência estimada acompanhando o buffer. Bloqueado até anexar o log bruto do `MetronomePerf`.

### Passo 7 — 7.8b-3 (**aval para IA**)
⏳ Bloqueado até o reteste a frio de *A Vila*.
- [ ] Versão do `onnxruntime-android` numa propriedade do Gradle e A/B **`1.22.0` vs `1.23.2`** em *A Vila* e *Abandoned*:
  tokens, F1, tempo, grade (ms), ops `com.microsoft` e tamanho do APK. Nunca *nightly*.
- **Telemetria:** nos AARs medidos, da `1.29.0` em diante há um `ContentProvider` que carrega a lib no boot e telemetria da
  Microsoft ligada por padrão. Até a `1.28.0` não há. A `1.32.0` soma ainda +18,1 MB (36,3 MB contra 18,2 MB).
- As threads do XNNPACK já foram ajustadas na V7.5 (`StudioOnnx.kt:293-303`). **NNAPI** e **QNN** ficam fora.

### Passo 8 — 7.8b-4 (plataforma)
✅ Validado S25 em 31/12/2026 (APK `18352544258`) e na `main` em `2e4dabc`.
- [x] ✅ Validado S25 — **PR 1 (#43, merge `7b2ed89`)**: páginas de 16 KB. `libstagereaper_audio.so` por flags de link no CMake, Oboe
  1.9.3 e `alphaSkia-android` 3.5.147 (alphaTab segue na 1.8.4, `onnxruntime` na 1.22.0). `VideoRecorderManager.kt` e a CameraX, que
  só ele usava, foram removidos: código morto, o vídeo é Camera2. O `build.yml` exige as 6 libs em 16 KB, sem exceções.
- [x] ✅ Validado S25 — **PR 2 (#44, merge `2e4dabc`)**: `compileSdk` e `targetSdk 36`, ponta a ponta (`StageEdgeToEdge.kt`), teclado com
  `adjustPan` e predictive back desligado até o Compose subir.
- O S25 usa páginas de 4 KB: o teste nele prova que nada quebrou. O alinhamento em 16 KB é medido no CI.

### Passo 8.1 — v7.8c-ui (polimento de paisagem/UI)
🔧 Planejado, sem código. PR dedicado, prioridade para a aba Vídeo em paisagem. Itens no Bloco 10 de `docs/VALIDACOES_V7_8.md`.

### Preparo para o Google Play
Planejado, sem data e sem código. Páginas de 16 KB e `targetSdk 36` já estão prontos.
- [ ] Gerar AAB.
- [ ] Remover o Token de leitura embutido no build.
- [ ] Separar o atualizador interno (`REQUEST_INSTALL_PACKAGES`) da versão da loja.

### Passo 9 — 7.8.5-2 (Estúdio)
✅ Validado S25, na `main` (PR #30, merge `9d2d69c`):
- [x] Grid tool em Kotlin sobre o `.beatmap` **v5** (âncoras e nomes de seção em `vs_cache/<id do VS>.secoes.json`, dentro do
  Backup `.ZIP`).
- [x] Editor simplificado: **copiar/colar compasso**, em `StudioScoreEditor*`.

### Passo 10 — 7.9 (integrações e exportação)
- [ ] ZIP de stems (WAV/M4A); **depois** dele, mixdown e L-R com `Igual ao mixer`. Nunca instanciar um segundo
  `AudioEngine`.
- [x] Exportar o Setlist em PDF/texto de palco (`PdfDocument` do Android, sem lib nova): ✅ Validado S25, na `main` (PR #31, merge `65056f0`).
- [x] TalkBack básico nos controles do Palco, do Setlist e do Spotify: ✅ Validado S25, na `main` (PR #31).
- [ ] Teclado/pedal HID. Mix do Palco independente do Estúdio.
- [ ] **Behringer XR12:** começa **só com leitura e mute** (`StageOscClient` em thread própria, UDP 10024, `/xremote` a cada
  9 s).
- [ ] **Amazfit:** validar a MediaSession no relógio.
- **Ideia futura:** fade-in / fade-out automático por marcador.

### Cortados
Separação de guitarra solo vs base · Click `0.5x` · exportação em MP3 · Cast · `.beatmap` v6.

### Adiados
- **alphaTab 1.9:** exige migração de toolchain (Kotlin 2.4, `compileSdk 36`) e soma ~6,5 MB. O `compileSdk 36` já está
  pronto, e os 16 KB não dependem mais dela: a `alphaSkia-android` 3.5.147 entrou sozinha no Passo 8.
- **Cifra por Chroma**, **guias de voz**, **Cut Regions** e **`Tocar seguida`** (depende do evento de fim e de uma carga de
  VS mais leve).
- **Backlog sem data:** timbre do Click (pede C++) e teleprompter/HDMI.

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

## GUARDA DO DEX (POLÍTICA)

`tools/ci/dex_guard.py` roda no CI depois do build e derruba o build em qualquer violação:
- todo método do app com até 120 registradores e 3500 instruções;
- exceção só para a dívida de `tools/ci/dex_baseline.txt` (27 métodos), que funciona como catraca: nenhum pode crescer;
- teto absoluto de 250 registradores para qualquer método.

Os tetos de trabalho, mais rígidos, estão no `CLAUDE.md`. Estourou, extraia helpers; nunca suba teto. Origem da regra: Aba 1,
4ª entrega da v7.3, em `docs/HISTORICO_V7_0_A_V7_6.md`.
