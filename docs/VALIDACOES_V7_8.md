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
