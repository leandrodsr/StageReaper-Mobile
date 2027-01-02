# Validações da V7.8: acertos e erros

Diário obrigatório. Cada rodada acrescenta um bloco **no fim** e nunca apaga os anteriores: quando um item muda de estado, o
bloco novo diz isso. Regras em `CLAUDE.md` (seção 2.1); status em `CRONOGRAMA_V7_ESTUDIO.md`.

- `✅ Validado S25` só entra com confirmação explícita do Leandro no aparelho.
- **P0** quebra o show · **P1** atrapalha o uso · **P2** acabamento.

---

## Bloco 1 — 29/12/2026: consolidado até a `main` em `65056f0`

Base: PRs #22 a #31 na `main`, Run `52547291156` verde (502 testes JVM, 14 nativos).

### Acertos (✅ Validado S25)
| Item | Origem |
|---|---|
| v7.8a-1 inteira: transporte e MediaSession fora do Compose | PR #22 |
| Ícones locais e barra inferior do Setlist | PR #25 |
| `.sf2` personalizada sobrevive ao apagar um pacote | PR #26 |
| Restaurar original da IA | PR #26 |
| Backup `.ZIP` antigo continua compatível | PR #30 |
| Barrinha fixa compacta do Spotify em Prévia, ao rolar | PR #29 |
| Visual geral de ♪ Música (`StageSongSettingsSheet`), ✓ Show (Pronto para o show) e Mixer | PR #28 |

### Erros / bugs abertos (🔧)
| # | Prior. | Onde | O que acontece |
|---|---|---|---|
| E1 | **P0** | Transporte | O Click continua quando o VS fora da lista do Spotify para |
| E2 | **P1** | Cifra | Texto cortado à direita e embaixo; cabeçalho gigante; `Apagar cifra` exposto; dois "Tom" |
| E3 | **P1** | Partitura | Números espremidos em pé (`131313`); falta `Pauta+TAB \| Só TAB \| Só Pauta`; destaque verde sólido pesado; copiar não aparece ao selecionar |
| E4 | **P1** | Gravar | Ordem invertida (`Entrada \| VS \| Click` lá embaixo); estética metálica antiga; "entrar no ar"; cards gigantes com lixeira vermelha exposta |
| E5 | **P1** | Mixer | Barra branca de `100%` cobre o rótulo "Master" |
| E6 | P2 | Mixer | Presets truncados (`Direto (Interface...`, `Mic do Apar...`) |
| E7 | P2 | Setlist | Cabeçalho cortado (`28 min com ...`) |
| E8 | P2 | ♪ Música | Bolinhas de `Cor no Setlist` em 6+2 |
| E9 | P2 | ✓ Show | Selo "Tudo pronto" com 33 de 40 músicas sem VS |
| E10 | P2 | Estúdio | Player em `c. 44` e Cifra em `43`; player em `c. 49` e Partitura no `50` |
| E11 | P2 | Setlist e ♪ Música | Falta o card de vínculo (Setlist · VS manual · Spotify somente leitura) e o botão `► Palco` |

### Pendentes reais de teste fino no S25 (🧪, sem validação inventada)
- [ ] Click na tela de bloqueio com Sync Link ligado, e `►|` com busca ativa.
- [ ] Aviso "Saída Bluetooth: atraso alto" com um aparelho Bluetooth de verdade.
- [ ] `Tom +2 / Capo 2` na cifra: sair, voltar e conferir se ficou salvo.
- [ ] Dica do piano vazio uma única vez, numa transcrição nova sem piano.
- [ ] Modo show e travas em uso real.
- [ ] PDF com 40 músicas e TalkBack.
- [ ] #27: Click sem refazer a contagem; cifra mantém a sincronia ao apagar a partitura; fila única de metadados; rótulo
  "Saída Bluetooth".
- [ ] #28: Blocos e Desfazer no Mixer.
- [ ] #29: seções no Cockpit e saltos em Loops.
- [ ] #30: Grid tool e copiar/colar compasso.

### Coletas no S25 (⏳ bloqueio físico)
- [ ] `MetronomePerf`: Click no alto-falante e no `WZ-BT5.0`.
- [ ] `AlphaTabPerf`: entrar no Estúdio duas vezes.
- [ ] *A Vila* a frio, em Personalizado. A coleta base de 28/12/2026 já está no cronograma.

### Próximo portão permitido
Fechar a v7.8e → validar no S25 → Release `V7.8` → Passo 6 (`7.8b-2`, C++, com aval).

---

## Bloco 2 — 29/12/2026: portão v7.8e nos PRs #32 a #35

Nada aqui foi testado no aparelho: os testes são JVM, nativos e CI. Todos os erros E1 a E11 do Bloco 1 passaram de 🔧 para 🧪.

### Acertos (🧪 Em PR, aguarda S25)
| # | PR | O que mudou |
|---|---|---|
| E1 | #33 | O Click segue o VS por uma regra única no poller: VS que para por qualquer caminho (fim, troca, exclusão, outra tela) para o Click quando o Sync Link está ligado |
| E2 | #34 | Cifra quebra por palavra na largura da tela, com o acorde preso à sílaba; barra de 46 dp; `Tom cifra` separado do `♯ Tom`; Apagar cifra no ⋮ |
| E3 | #34 | Pauta+TAB, Só TAB, Só Pauta; em pé, rolagem em linha (padrão) ou página, 80% a 150%; compasso ativo com ~11% e contorno; Copiar, Colar e Desfazer na tela |
| E4 | #35 | FONTES e REC na primeira tela, visual limpo, lista de 1 linha, Excluir no ⋮ |
| E5, E6 | #33 | Barra dos faders fora do rótulo; presets com o nome inteiro em 2 linhas |
| E7, E8, E9, E11 | #33 | Cabeçalho do Setlist, cores em 4×2, selo do ✓ Show, card de vínculo e `► Palco` |
| E10 | #34 | Compasso único (abaixo) |

**E10, a causa.** `c. 44 × 43`: a Cifra contava os compassos inteiros gravados na transcrição, sem a anacruse, e mostrava só o
compasso em que a linha começa. Agora lê o mapa do VS, como o player. `c. 49 × 50`: a pauta guarda a anacruse como compasso 1
(`barOffset = −1`) e o alphaTab 1.8.4 desenha a posição no arquivo, sem opção de mudar. O player mostra os dois: `c. 49 · ♪ 50`.

### Erros corrigidos no caminho
- **Gravar, P1:** salvar o nome de uma gravação vinculava sozinho a uma música de nome parecido (feria o vínculo manual).
- **Gravar, P1:** renomear apagava o vínculo que tinha sido feito pela edição do Setlist.
- **Gravar, P2:** renomear com outra banda ativa perdia a música vinculada nos metadados.

### Só registrado (fora do escopo)
- **Fim natural da música:** o motor C++ para o Click junto com o VS mesmo com o Sync Link desligado (`AudioEngine.cpp`, perto da
  linha 3133). Precisa de aval; cabe no Passo 6.
- **Copiar nota não leva técnicas** (bend, slide, ghost): levar exigiria clonar objetos do alphaTab. Copiar compasso leva tudo.
- **Trocar de música no Setlist** carrega o VS vinculado a ela e para o que estava tocando, como sempre foi.

### Pendentes reais de teste fino no S25
Continuam abertos **todos** os do Bloco 1 (testes finos dos PRs #22 a #31 e as três coletas físicas). Somam-se:
- [ ] Click parando com o VS avulso, com a tela acesa e bloqueada.
- [ ] Cifra em pé e deitado, em letra pequena e grande; ◫; compasso igual ao do player.
- [ ] Partitura em linha e em página; peso do destaque; número `♪`.
- [ ] Copiar nota e compasso, colar, desfazer, sair e voltar.
- [ ] Gravar em pé e deitado; nome automático, renomear, compartilhar, + Usar como VS, Excluir no Modo show.

### Dex-guard (registradores/instruções, CI)
| Método | `main` `65056f0` | v7.8e | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 25 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou.

### Próximo portão permitido
Validar o APK do PR #35 no S25 → merge dos 4 PRs com aval → Release `V7.8` → Passo 6 (`7.8b-2`, C++, com aval).

---

## Bloco 3 — 29/12/2026: v7.8 validada no S25 e fechada

O Leandro testou no S25 o APK `18161008445` (Run `52558407881`) e confirmou os 8 itens do roteiro da v7.8e e os testes finos
pendentes dos PRs #22 a #31. Depois aprovou os merges.

### Acertos (✅ Validado S25)
- **PRs #22 a #31:** todos os testes finos listados como pendentes no Bloco 1.
- **PRs #32 a #35 (v7.8e):** E1 a E11 passam de 🧪 para ✅, junto com os testes somados no Bloco 2 (Click com VS avulso, Cifra,
  Partitura, copiar e colar, Gravar) e os três bugs corrigidos na aba Gravar.

| PR | Merge na `main` |
|---|---|
| #32 | `769fa10` |
| #33 | `5fe80ad` |
| #34 | `e7e2d42` |
| #35 | `33b210d` |

### Erros
Nenhum P0 ou P1 aberto conhecido. Continuam só registrados, sem correção:
- No fim natural da música o motor C++ para o Click mesmo com o Sync Link desligado. Cabe no Passo 6.
- Copiar nota não leva técnicas (bend, slide, ghost). Copiar compasso leva tudo.

### Pendentes reais
- ⏳ **Bloqueado:** reteste a frio de *A Vila*, em Personalizado. Bloqueia só o Passo 7 (`7.8b-3`, ONNX).
- `MetronomePerf` e `AlphaTabPerf`: ok no uso do S25, mas log bruto ainda não anexado ao repo para calibrar constantes no
  `LatencyTuner`. Nenhum número foi registrado como coletado.

### Dex-guard
Igual à tabela do Bloco 2, porque o código da `main` em `33b210d` é o mesmo do PR #35. Nenhum teto subiu; dívida 24 de 27.

### Próximo portão permitido
Release `V7.8` fechada. Único portão liberado: **Passo 6** (`7.8b-2`, C++), um PR por item.

---

## Bloco 4 — 30/12/2026: Passo 6 (`7.8b-2`, C++) em 3 PRs empilhados

Nada aqui foi testado no aparelho: os testes são JVM, nativos e CI. Base: `fda4053` (tag `V7.8`).

### Acertos (🧪 Em PR, aguarda S25)
| PR | Branch | O que mudou |
|---|---|---|
| 1 (#37) | `claude/v7.8b-2-fim-e-click` | O motor conta o fim natural do VS e o app lê cada fim uma vez. Com o Sync Link desligado o Click continua. `Carregar próxima` funciona |
| 2 (#38) | `claude/v7.8b-2-fade-2s` | Pausar abaixa só o VS em 2 s; Play no meio volta em 0,15 s; Click seco |
| 3 | `claude/v7.8b-2-latency-audit-docs` | Auditoria da latência ([`AUDIT_LATENCIA_V78B2.md`](AUDIT_LATENCIA_V78B2.md)) e docs, sem código |

**Escolhas onde o cronograma não detalhava:**
- O fade vale para **Pausar**. **Parar**, troca de música, seek, fim de gravação e cabo desconectado seguem imediatos.
- 2º toque durante o fade = Play, sem contagem. A anotação de 25/12 falava em "2º toque corta na hora"; o pedido do Passo 6 pede
  retomada limpa, e ela venceu. Corte seco: **Parar** na tela de bloqueio.
- O ganho do fade entra depois do volume do usuário, então também vai para a gravação em andamento.
- Fade que alcança o fim da faixa é pausa: não carrega a próxima.
- Click e VS que entraram juntos com o Sync Link desligado (ex.: gravação com Click) continuam parando juntos, como na V7.8.
- A próxima música não carrega gravando, no Estúdio, no Ajustar grade nem com VS avulso.

### Erros corrigidos no caminho
- **Loop A–B até o último instante da faixa** encerrava a música em vez de voltar (`AudioEngine.cpp`). Teste: `vsend_test`.
- **Contagem cancelada pelo botão do Click** ficava devendo o Play: ligar só o Click depois soltava o VS. Teste:
  `countin_cancel_test`.
- **Cache de VS vazio** deixava o VS da música anterior carregado. Teste: `VsCacheFileTest`.
- **Bancada `tools/beatmap-lab/run_all.sh`** não compilava desde a entrada do `StudioSynth.cpp`.

### Só registrado (fora do escopo)
- `stopTransportIfEnded()`, citada no pedido, não existe no repositório. O papel é do `ClickFollow` com o `StageTransportLoop`.
- Copiar nota não leva técnicas (bend, slide, ghost), como no Bloco 3.

### Pendentes reais
- [ ] Testar no S25: fim natural com Sync Link ligado e desligado, `Carregar próxima` (com e sem VS), fade inteiro e interrompido, no
  alto-falante, no `WZ-BT5.0` e com a tela apagada.
- ⏳ **Bloqueado:** `LatencyTuner`, até anexar o log bruto do `MetronomePerf`.
- ⏳ **Bloqueado:** reteste a frio de *A Vila*, em Personalizado. Trava só o Passo 7 (`7.8b-3`, ONNX).
- `AlphaTabPerf`: log bruto ainda não anexado.

### Dex-guard (registradores/instruções, CI)
| Método | V7.8 `fda4053` | Passo 6 | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. Medido no PR 2 (Run `52664771775`); o PR 3 não mexe em
código. PR 1: Run `52663666955`, 556 testes JVM e 15 nativos. PR 2: 563 JVM e 17 nativos (V7.8: 542 e 14).

### Próximo portão permitido
Validar o APK do PR 3 no S25 → aval do Leandro → merges na ordem PR 1 → PR 2 → PR 3 (Merge commit).

---

## Bloco 5 — 30/12/2026: Passo 6 validado no S25 e chave de fade no #38

O Leandro testou no S25 o APK `18207305029` (Run `52666424122`) e confirmou os 7 itens do roteiro do Bloco 4. Antes dos merges, pediu
trocar o fade fixo de 2 s por uma chave configurável. A chave ainda **não** foi testada no aparelho.

### Acertos
| Item | PR | Status |
|---|---|---|
| Fim natural, Click com Sync Link ligado e desligado, `Carregar próxima` com e sem VS | #37 | ✅ Validado S25 |
| Fade fixo de 2 s, Play no meio, seek e troca de música, no alto-falante, no `WZ-BT5.0` e com a tela apagada | #38, até `a86a0b9` | ✅ Validado S25 |
| Auditoria da latência e docs | #39 | ✅ Validado S25 |
| **Fade ao pausar** configurável: `0 s`, `0,5 s` (padrão), `1 s`, `2 s`, em Ajustes no Palco (Palco e Estúdio) e por música | #38, `444ed91` e `d31b1e7` | 🧪 Em PR (aguarda S25) |

**Como ficou a chave:**
- Precedência numa função só (`PauseFade.effectiveMs`): música, modo ativo, `500 ms`. Fora do Estúdio vale o modo Palco.
- Motor: `0..4000 ms`. A duração vai dentro do estado atômico do fade, então mudar a configuração no meio só vale no próximo.
- Curva em S (cosseno), a mesma em todas as durações. `0 s` é essa curva em 5 ms. Play no meio volta em 0,15 s.
- Guardada no workspace e na música (pelo id), então vai no Backup `.ZIP`. Backup antigo cai em `0,5 s` e `Padrão`.
- VS avulso usa o modo, não o ajuste da música aberta.
- **Decisão de 30/12:** 2º toque retoma a música. Substitui a nota de 25/12 ("2º toque corta na hora").
- Pausar gravando leva o fade para a gravação; a folha de Ajustes avisa.

### Erros
Nenhum P0 ou P1 aberto conhecido. Nenhum bug novo do app nesta rodada.

### Pendentes reais
- [ ] Testar no S25 a chave **Fade ao pausar**: as 4 durações no Palco e no Estúdio, por música, gravando e no `WZ-BT5.0`.
- ⏳ **Bloqueado:** `LatencyTuner`, até anexar o log bruto do `MetronomePerf`.
- ⏳ **Bloqueado:** reteste a frio de *A Vila*, em Personalizado. Trava só o Passo 7 (`7.8b-3`, ONNX).
- `AlphaTabPerf`: log bruto ainda não anexado.

### Dex-guard (registradores/instruções, CI)
| Método | V7.8 `fda4053` | #38 com a chave | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. Medido no #38 (Run `52829909684`): 571 testes JVM e 17 nativos.

### Próximo portão permitido
Testar a chave no APK do #39 → aval do Leandro → merges #37 → #38 → #39 (Merge commit, sem Squash).

---

## Bloco 6 — 30/12/2026: Passo 6 fechado na `main`

O Leandro testou no S25 o APK `18275775561` (Run `52831656347`) e confirmou tudo: fade no Palco, no Estúdio e por música, 2º toque
retomando, Gravar, VS avulso, troca de duração durante o fade e `WZ-BT5.0` com a tela apagada. Depois aprovou os merges.

### Acertos (✅ Validado S25)
| Item | PR | Merge na `main` |
|---|---|---|
| Fim natural, Click com Sync Link ligado e desligado, `Carregar próxima` | #37 | `6f1fcc5` |
| **Fade ao pausar** configurável (passa de 🧪 para ✅) | #38 | `477591a` |
| Auditoria da latência e docs | #39 | `04e75b1` |

### Erros
Nenhum P0 ou P1 aberto conhecido. Nenhum erro novo no aparelho.

### Pendentes reais
- ⏳ **Bloqueado:** reteste a frio de *A Vila*, em Personalizado. Trava só o Passo 7 (`7.8b-3`, ONNX).
- ⏳ **Bloqueado:** `LatencyTuner`, até anexar o log bruto do `MetronomePerf`.
- `AlphaTabPerf`: log bruto ainda não anexado.
- O Passo 6 está na `main`, mas não na Release pública: a V7.8 publicada é de `fda4053`.

### Dex-guard (registradores/instruções, CI)
| Método | V7.8 `fda4053` | `main` `04e75b1` | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. Medido na `main` (Run `52837473034`): 571 testes JVM e 17 nativos.

### Próximo portão permitido
Passo 8 (`7.8b-4`: `targetSdk 35` e páginas de 16 KB), em rodada própria.

---

## Bloco 7 — 31/12/2026: V7.8.1 em PR (#41)

Ponto de retorno público antes do Passo 8. O código do app é o da `main` em `a2feef3`, já validado no S25; o PR só muda a versão, a
fórmula do `versionCode`, a validação do `release.yml` e os docs. O APK com a numeração nova ainda **não** foi instalado no aparelho.

### Acertos
| Item | Commit | Status |
|---|---|---|
| Fórmula maior × 10000 + menor × 100 + patch, aceitando `X.Y` e `X.Y.Z` (menor e patch de 0 a 99) | `5e14544` | 🧪 Em PR (aguarda S25) |
| `versionName` 7.8.1, `versionCode` 70801 (a V7.8 é 708) | `f2b157c` | 🧪 Em PR (aguarda S25) |

Conferido no Gradle e na expressão do `release.yml`, com 15 versões: 7.8.1 = 70801, 7.9 = 70900, 7.10 = 71000 e 8.0 = 80000; `7`,
`7.100`, `7.8.100`, `7.08` e `7.8.1.1` são recusadas nos dois.

### Erros
Nenhum P0 ou P1 aberto conhecido. A fórmula antiga recusava `X.Y.Z` e o build falharia com `7.8.1`; corrigido neste PR.

### Pendentes reais
- [ ] Aval do Leandro para o merge do #41 e o `release.yml` da V7.8.1.
- [ ] No S25: atualizar da V7.8 para a V7.8.1 pelo Perfil, sem desinstalar.
- ⏳ **Bloqueado:** reteste a frio de *A Vila*, em Personalizado. Trava só o Passo 7 (`7.8b-3`, ONNX).
- ⏳ **Bloqueado:** `LatencyTuner`, até anexar o log bruto do `MetronomePerf`.
- `AlphaTabPerf`: log bruto ainda não anexado.

### Dex-guard (registradores/instruções, CI)
| Método | V7.8 `fda4053` | V7.8.1 `f2b157c` | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. Medido no #41 (Run `52974901104`): 571 testes JVM e 17 nativos.

### Próximo portão permitido
Aval do Leandro → merge do #41 → `release.yml` (V7.8.1) → docs vivos → Passo 8 (`7.8b-4`), em rodada própria.

---

## Bloco 8 — 31/12/2026: V7.8.1 publicada e validada no S25

O Leandro aprovou o merge do #41 e a Release. Depois atualizou o S25 por cima da V7.8, sem desinstalar: o app mostrou 7.8.1, o Setlist
continuou intacto e o play/pause com fade funcionou. As notas já estão na Release.

### Acertos (✅ Validado S25)
| Item | Onde |
|---|---|
| Fórmula nova do `versionCode` e versão 7.8.1 (passa de 🧪 para ✅) | #41, merge `35c95ef` |
| Release V7.8.1, com tag em `35c95ef` | `release.yml` Run `52983179432` |

APK oficial: 64.763.940 bytes, `versionCode` 70801, assinado com a chave fixa, SHA-256
`127a34c6ab6279e755d6d2002fbba2e6bdf2129064e00ed377f6f795eb7c8aac` (igual ao `.sha256` publicado).

### Erros
Nenhum P0 ou P1 aberto conhecido. Nenhum erro novo no aparelho.

### Pendentes reais
- ⏳ **Bloqueado:** reteste a frio de *A Vila*, em Personalizado. Trava só o Passo 7 (`7.8b-3`, ONNX).
- ⏳ **Bloqueado:** `LatencyTuner`, até anexar o log bruto do `MetronomePerf`.
- `AlphaTabPerf`: log bruto ainda não anexado.

### Dex-guard (registradores/instruções, CI)
| Método | V7.8 `fda4053` | V7.8.1 | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. Métodos medidos no #41 (Run `52974901104`); na `main` (Run `52980742551`), dex-guard
OK com dívida 24/27, 571 testes JVM e 17 nativos.

### Próximo portão permitido
Passo 8 (`7.8b-4`: páginas de 16 KB e `targetSdk 36`), em rodada própria.

---

## Bloco 9 — 31/12/2026: Passo 8 em PR (#43 e #44)

Páginas de 16 KB e `targetSdk 36`, em 2 PRs empilhados e sem merge. Nada foi testado no S25 ainda. Versão, `onnxruntime` 1.22.0 e
alphaTab 1.8.4 não mudaram.

### Acertos
| Item | PR | Status |
|---|---|---|
| `libstagereaper_audio.so` em 16 KB (flags de link; NDK r26.1 mantido, nenhum `.cpp`/`.h` tocado) | #43 | 🧪 Em PR (aguarda S25) |
| Oboe 1.8.1 → 1.9.3, a primeira com a lib em 16 KB | #43 | 🧪 Em PR (aguarda S25) |
| alphaSkia-android 3.4.135 → 3.5.147, com aval do Leandro; alphaTab segue 1.8.4 | #43 | 🧪 Em PR (aguarda S25) |
| CameraX e `VideoRecorderManager.kt` removidos, com aval do Leandro: código morto, a aba Vídeo usa Camera2 | #43 | 🧪 Em PR (aguarda S25) |
| `build.yml` confere `zipalign -P 16`, ELF LOAD e GNU_RELRO (regra literal do guia) e exige exatamente as 6 libs (`tools/ci/check_16kb.py`) | #43 | 🧪 Em PR (aguarda S25) |
| `compileSdk 36`, `targetSdk 36` (era 34) e plataforma 36 nos workflows; AGP 8.9.1 mantido | #44 | 🧪 Em PR (aguarda S25) |
| Ponta a ponta: barra de cima, cápsula do monitor e 13 diálogos largos (`StageEdgeToEdge.kt`) | #44 | 🧪 Em PR (aguarda S25) |
| Voltar: opt-out do predictive back; teclado com `adjustPan` | #44 | 🧪 Em PR (aguarda S25) |

#### Libs arm64-v8a (LOAD antes na V7.8.1 → agora, medido no CI)
| `.so` | Origem | LOAD | GNU_RELRO agora | ZIP 16 KB |
|---|---|---|---|---|
| `libstagereaper_audio.so` | nossa | 4 KB → 16 KB | ok | ok |
| `liboboe.so` | Oboe 1.9.3 | 4 KB → 16 KB | ok | ok |
| `libonnxruntime.so` e `libonnxruntime4j_jni.so` | ONNX 1.22.0 | já era 16 KB | ok | ok |
| `libc++_shared.so` | NDK r26.1 | já era 16 KB | ok | ok |
| `libalphaskiajni.so` | alphaSkia 3.5.147 (só a parte nativa) | 4 KB → 16 KB | ok | ok |

A `libimage_processing_util_jni.so` (CameraX) estava na V7.8.1 e saiu do APK. APK de teste: 62.992.647 bytes (V7.8.1: 64.763.940).

### Erros
- 🔧 Predictive back desligado no manifesto: os menus suspensos do Compose 1.6 só fecham pela tecla Voltar. Sai quando o Compose subir.

### Pendentes reais
- [ ] Teste no S25 do APK do #44 e aval do merge dos dois PRs (primeiro o #43).
- Para publicar no Google Play ainda faltam, fora do Passo 8: AAB, a atualização por dentro do app (`REQUEST_INSTALL_PACKAGES`) e o Token
  de leitura embutido no APK.
- ⏳ **Bloqueado:** reteste a frio de *A Vila*, em Personalizado. Trava só o Passo 7 (`7.8b-3`, ONNX).
- ⏳ **Bloqueado:** `LatencyTuner`, até anexar o log bruto do `MetronomePerf`. A coleta agora deve usar o APK com o Oboe 1.9.3.
- `AlphaTabPerf`: log bruto ainda não anexado.

### Dex-guard (registradores/instruções, CI)
| Método | `main` `1641308` | #44 `29b368b` | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. #43 (`7373f13`) no Run `53020313046` (571 testes JVM e 17 nativos); #44
(`29b368b`) no Run `53021625729` (576 JVM e 17 nativos, APK `18352544258`).

### Próximo portão permitido
Teste no S25 → aval → merge do #43 e do #44 → docs vivos.

---

## Bloco 10 — 31/12/2026: Passo 8 validado no S25 e na `main`

O Leandro testou o APK `18352544258` no S25, aprovou a parte funcional e o ponta a ponta e deu o aval do merge. Tudo o que estava 🧪 no
Bloco 9 passa para ✅.

### Acertos (✅ Validado S25)
| Item | PR |
|---|---|
| Áudio com o Oboe 1.9.3, também no Bluetooth `WZ-BT5.0`; WAV gravado com a tela apagada | #43 |
| MP4 pela Camera2, câmeras frontal e traseira, já sem a CameraX e o `VideoRecorderManager.kt` | #43 |
| Partitura com `alphaSkia-android` 3.5.147 (alphaTab 1.8.4): zoom e rotação | #43 |
| Transcrição no aparelho com `onnxruntime` 1.22.0 | #43 |
| `targetSdk 36` e `compileSdk 36`: ponta a ponta, teclado com `adjustPan`, gesto Voltar e tela de bloqueio | #44 |

Merges: #43 em `7b2ed89` e #44 em `2e4dabc`. As 6 libs estão em 16 KB sem ressalva (LOAD, RELRO e `zipalign`). Isso é medido no CI: o S25
usa páginas de 4 KB.

### Erros
Nenhum P0 ou P1 aberto conhecido. Os achados visuais do teste não bloqueiam o uso e ficam para o PR dedicado `v7.8c-ui`.

#### 🔧 Pendências visuais de paisagem/UI (nada corrigido ainda)
- [ ] **Aba Vídeo em paisagem (prioridade):**
  - tela fatiada em 5 colunas, com um painel escuro vazio;
  - preview 16:9 cortado para ~1:1, com ~44% de perda lateral;
  - cantoneiras cinzas só em paisagem, coladas no zoom;
  - selo de formato inconsistente: `1080p•60p` em pé e `1080p•60p•HEVC` deitado.
- [ ] **Barra lateral esquerda em paisagem:** corta o "r" final de "Afinador" ("Afinado") em todas as abas.
- [ ] **Cabeçalho duplo em paisagem:** ocupa altura demais e muda de tela para tela (Gravar sem a linha 1; Estúdio sem temperatura e
  IN/OUT). Causa cortes em:
  - Letra: a 3ª linha fica atrás do mini player;
  - Mixer: botões `−`/`+` e ENTRADA cortados;
  - Mapa: apertado;
  - VS: só 1 item visível.
- [ ] **Palco → Cockpit em retrato:** bolinhas de Vol. Click e Vol. VS cortadas na barra inferior.
- [ ] **Estúdio em paisagem:** `A−`/`A+` ausentes, `⋮` solto no meio da tela e contador `c. 26 • ♪ 27` diferente do compasso 27
  destacado.
- [ ] **Gravar:** timer em `00:00:13` com "Pronto para gravar"; em paisagem, a legenda `-60` / `S25 • ESTÉREO` / `0 dB` aparece cortada.
- [ ] **Afinador (Canvas):** "0" sobre a risca verde, "CENTS" atravessado pela agulha e, em retrato, `♭`/`#` colados ao arco inferior.
- [ ] **Loops em paisagem:** pílula `~ c. 1` esticada demais.

#### Dívida conhecida
- 🔧 Predictive back desligado no manifesto até o Compose subir (Bloco 9).

### Pendentes reais
- ⏳ **Bloqueado:** reteste a frio de *A Vila*, em Personalizado. Trava só o Passo 7 (`7.8b-3`, ONNX).
- ⏳ **Bloqueado:** `LatencyTuner`, até anexar o log bruto do `MetronomePerf`, agora com o Oboe 1.9.3.
- `AlphaTabPerf`: log bruto ainda não anexado.
- Planejados, sem código: `v7.8c-ui` (lista acima), Passo 10 (`7.9`) e o preparo para o Google Play (AAB, tirar o Token embutido e separar o
  atualizador interno).

### Dex-guard (registradores/instruções, CI)
| Método | Antes, `1641308` | `main` `2e4dabc` | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. `main` depois do #43: Run `53055557122` (571 testes JVM e 17 nativos). Depois do #44: Run
`53056614677` (576 JVM e 17 nativos).

### Próximo portão permitido
PR dedicado `v7.8c-ui`, em rodada própria.

---

## Bloco 11 — 31/12/2026: `v7.8c-ui` em PR (aguarda S25)

Polimento visual da lista do Bloco 10, a partir de `9218eed`. Tudo aqui é 🧪: passou na JVM e no CI, e ninguém viu ainda no aparelho.

### Acertos (🧪 Em PR, aguarda S25)
| Área | O que mudou |
|---|---|
| Vídeo deitado | Quadro inteiro na proporção do arquivo; controles translúcidos por cima; zoom sem cantoneiras; coluna Galeria/REC/Inverter à direita; selo `1080p•60p•HEVC` também em pé; olho = modo imersivo, com volta ao sair da aba |
| Barra lateral | A letra se ajusta à largura livre e "Afinador" cabe; a barra continua com 84 dp |
| Cabeçalho | Deitado, 1 linha de 40 dp; Gravar passa a ter o mesmo cabeçalho; avatar sem nome em pé e deitado |
| Palco | Em pé, o anel cede altura aos faders; `c. X/Y` só no anel; mais conteúdo deitado em Letra, Mapa e VS; pílula de Loops no tamanho do texto |
| Mixer | Blocos de 84 dp deitado, ENTRADA em 1 linha, indicador de rolagem e aviso âmbar/vermelho do Master acima de 100% |
| Gravar | Legenda do nível visível deitado, título com linha própria em pé e música na lista quando o vínculo já existe |
| Afinador | Sem "0" e sem "CENTS" no arco, `♭`/`♯` longe do aro, leitura numa linha em pé, "Cromático / Cordas" completo deitado |
| Estúdio | Faixa do título na tela toda com `⋮` no canto, `A−`/`A+` deitado, folga na divisória, °C só a partir de 40 |
| Setlist | Auditado no código: herda o cabeçalho fino, busca e teclado não mudaram |

### Erros
- 🧪 Corrigido: tocar para focar no Vídeo deitado mirava outro ponto da cena (`StageVideoEngine.kt`, `f1e14b9`).
- 🧪 Corrigido: cronômetro do Gravar parado em `00:00:13` (`StageRecordBooth.kt`, `beb5c95`).
- Nenhum P0 ou P1 aberto conhecido.

### Pendentes reais
- Teste no S25, em pé e deitado, com atenção ao Vídeo nos dois lados da paisagem e na câmera frontal.
- `c. 26 • ♪ 27` no Estúdio é intencional: `c.` é o compasso do VS e `♪` o número desenhado na pauta, que conta a anacruse como compasso 1.
- ⏳ **Bloqueado:** reteste a frio de *A Vila* (Passo 7) e `LatencyTuner` (log bruto do `MetronomePerf`).
- 🔧 Predictive back desligado até o Compose subir.

### Dex-guard (registradores/instruções, CI)
| Método | Antes, `9218eed` | `v7.8c-ui` `16d78b9` | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 85/4214 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. Run `53066167825`.

### Próximo portão permitido
Teste do `v7.8c-ui` no S25 e aval do merge. Depois, os docs vivos (CLAUDE.md 2.2).

## Bloco 12 — 02/01/2027: `v7.8c-ui`, 2ª rodada depois do teste no S25 (aguarda S25)

O Leandro testou o APK `18372550147` no S25, mandou 34 prints e aprovou a auditoria inteira mais 4 ajustes. Onde este bloco difere do
Bloco 11, vale este. Tudo aqui é 🧪: passou na JVM e no CI, e ninguém viu ainda no aparelho.

### Acertos (🧪 Em PR, aguarda S25)
| Área | O que mudou |
|---|---|
| Gravar | Em pé, cabeçalho de 1 linha (40 dp) sem medidor repetido, com Tela e Sair nele; entrada e saída de áudio no menu do avatar; mesma ordem nos dois modos: relógio e medidor, fontes, REC, formato; "Gravações salvas" visível em pé |
| Vídeo | Deitado, imagem de 552 dp com a coluna do REC fora dela; relógio vermelho cheio e moldura fixa de 2 dp; "Marcar Corte" com lugar reservado; pílulas e topo com fundo escuro; MB na pílula do relógio (deitado) ou na linha do VU (em pé) |
| VS | Lixeira só dentro do lápis, com confirmação, e bloqueada no Modo show; título da biblioteca sem cartão |
| Setlist | Player do Spotify com largura mínima de 300 dp e letreiro parado; deitado com teclado, a busca fica inteira |
| Loops, Mapa, Afinador, Estúdio | Pílulas no tamanho do texto; Mapa com o mesmo número do anel; "Cromático / Cordas" completo e `♭`/`♯` com contraste; respiro à esquerda da partitura deitada |
| Cores | VS ciano, Click verde e entrada branca também em Gravar e Vídeo; temperatura âmbar a partir de 40 °C e vermelha a partir de 43 °C, pelo inteiro exibido, no app todo |

### Erros
- 🧪 **P0** corrigido (`6053643`): rolar o Mixer arrastava um bloco e mudava o volume (o Click foi de 50% a 95% sem querer). Agora o bloco só
  arrasta depois de segurar 300 ms; o toque em −/+ continua imediato.
- 🧪 Corrigido (`6053643`): tocar no fader do Palco com o volume acima de 100% derrubava o volume, e o percentual arredondava diferente do Mixer.
- 🧪 Corrigido (`6053643`): textos cortados embaixo, "Mudo" em 2ª linha e anel do Cockpit cortado. Causa comum: `Text` sem `lineHeight` ocupa
  24 sp, e a conta de encaixe usava o tamanho da fonte.

### Pendentes reais
- Novo teste no S25, em pé e deitado.
- Player do Spotify: o conserto do letreiro só rodou numa página de imitação; a página real precisa ser vista no S25.
- 🔧 Fader do Palco vai até 100% e o do Mixer até 130%: igualar fica para depois da V7.8.2.
- ⏳ **Bloqueado:** reteste a frio de *A Vila* (Passo 7) e `LatencyTuner` (log bruto do `MetronomePerf`).
- 🔧 Predictive back desligado até o Compose subir.

### Dex-guard (registradores/instruções, CI)
| Método | Antes, `16d78b9` | Agora, `a057f7b` | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4214 | 85/4214 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 24 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. Run `53313704229`.

### Próximo portão permitido
Novo teste do `v7.8c-ui` no S25 e aval do merge. Depois, os docs vivos (CLAUDE.md 2.2).

---

## Bloco 13 — 02/01/2027: `v7.8c-ui`, 3ª rodada, estilo câmera do S25 (aguarda S25)

O Leandro testou o APK `18471722969` e disse que os bugs melhoraram muito, com estes funcionando: Canal Click alinhado, linha de 100%, fundo
do topo legível ao sol, REC fora da imagem, título do Gravar inteiro e vínculo da gravação. Pediu um visual mais limpo. Onde este bloco
difere do Bloco 12, vale este. Tudo abaixo é 🧪: passou na JVM e no CI, e ninguém viu ainda no aparelho.

### Acertos (🧪 Em PR, aguarda S25)
| Área | O que mudou |
|---|---|
| REC (`ebf3892`) | Um botão só em Gravar e Vídeo: anel gelo, núcleo vermelho que vira quadrado, toque elástico e halo contínuo; no Gravar o halo segue o som. Sem moldura vermelha no card nem na tela |
| Vídeo (`c7206ab`) | Topo sem caixas, em pé numa faixa preta fora da imagem; gaveta "::" com Áudio/Mix, Filme/Codec, Timer, Nível e Palco; marcador só gravando; deck com miniatura, cadeado, REC, olho e inverter; zoom fosco com indicador que desliza; nível verde em 0° |
| Gravar (`2f1d607`) | Visor com estado, música, relógio, LEDs com pico e onda; "NÍVEL DO MIX" sem a entrada; formato em 1 linha e Reverb/Sala atrás do FX; deitado a cabine não rola; lista com hora e fontes de cada take |
| Mixer (`73379ef`) | "↺ Desfazer" na linha do preset; 4 presets inteiros em pé; Canal VS e Canal Click sem rolar deitado |
| Estúdio (`f93cac5`) | Deitado abre em Página com 2 pautas inteiras (4 a 6 compassos nos casos medidos); chave com nome, Página ou Tira, em pé e deitado |

### Erros
- 🧪 Corrigidos (`c7206ab`): faltava "dB" no "-∞" do Vídeo; título da música cortado em pé.
- O `◫` do Estúdio não trocava a leitura: escondia a coluna da direita. Isso foi para o menu ⋮ ("Esconder os controles").

### Pendentes reais
- Teste final no S25: Vídeo gravando, Gravar, Mixer, Estúdio, Palco, Setlist e Afinador.
- Em pé, o deck do Vídeo fica sobre a base da imagem, quase opaco: fora dela, a imagem teria só ~282 dp de largura.
- "NÍVEL DO MIX" é lido do arquivo do VS no ponto tocado, com o volume do VS; não inclui o Click. O motor não informa o nível de saída, e o
  C++ está travado.
- Puro/Mixado só age na entrada: uma gravação só de VS não leva a etiqueta "Mix". Gravações antigas mostram só ST ou MN.
- Player do Spotify: a página real ainda precisa ser vista no S25.
- 🔧 Fader do Palco vai até 100% e o do Mixer até 130%: igualar fica para depois da V7.8.2.
- ⏳ **Bloqueado:** reteste a frio de *A Vila* (Passo 7) e `LatencyTuner` (log bruto do `MetronomePerf`).
- 🔧 Predictive back desligado até o Compose subir.

### Dex-guard (registradores/instruções, CI)
| Método | Antes, `a057f7b` | Agora, `f93cac5` | Teto de trabalho |
|---|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4214 | 85/4214 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 23 | 27 |

Nenhum teto subiu e `dex_baseline.txt` não mudou. Run `53321448189`.

### Próximo portão permitido
Teste final do `v7.8c-ui` no S25 e aval do merge. Depois, os docs vivos (CLAUDE.md 2.2).
