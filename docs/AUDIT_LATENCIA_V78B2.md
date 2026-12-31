# Auditoria de latência da saída (v7.8b-2)

30/12/2026, só leitura de código (PR #39, na `main` em `04e75b1`). O Passo 6 fechou, e saiu na V7.8.1, sem o
`LatencyTuner`, que segue ⏳ Bloqueado até o log chegar. **Nenhuma constante, offset ou linha de áudio mudou.** O repositório não tem log bruto do `MetronomePerf`, então nenhum valor abaixo é medida do S25. "`LatencyTuner`" ainda é só um item do cronograma: não existe no código.

**Atualização de 31/12/2026:** o Passo 8 levou o Oboe de 1.8.1 para **1.9.3** (`main` em `2e4dabc`), sem mudar nenhum `.cpp` ou `.h`. A
tabela abaixo continua valendo. O Leandro testou o áudio no S25, também no Bluetooth `WZ-BT5.0`, mas o log bruto ainda não foi anexado. A
coleta tem de ser feita com um APK da `main` atual, porque a V7.8.1 publicada ainda usa o Oboe 1.8.1.

## O que o motor faz hoje
| Ponto | Onde | Situação |
|---|---|---|
| Buffer de saída | `AudioEngine.cpp`, `openOutputStream` | Fixo em 2 bursts, `LowLatency` + `Shared`; não reage a xrun |
| Latência estimada | mesma função (`mOutLatencyFramesEst`) | Buffer real + 1 burst, calculada uma vez ao abrir. Certa enquanto o buffer for fixo |
| Quem usa a estimativa | `renderOutputFrames`, casamento entrada × saída da gravação | Só quando o par de timestamps não é válido |
| Latência real | `serviceStreamClocks` (`calculateLatencyMillis`) | Alimenta o cursor da partitura (`StageScoreScreen.kt`) |
| Ajuste do músico | `mRecLatencyTrimMs` e atraso visual do Estúdio | Manuais. Não há offset por rota no código |
| Medição | `MetronomePerf.kt` | Uma linha a cada 2 s, só com o Click tocando, fora do callback |

O **Fade ao pausar** (#38) não muda nada disto: é um ganho aplicado ao VS dentro do bloco, não mexe em buffer, latência estimada nem
offsets. Se ele estiver ativo durante a coleta, não afeta os campos do `MetronomePerf`.

## Por que não calibrar agora
- Aumentar o buffer só se justifica se houver **xruns** no uso real. Sem o log não dá para saber se eles existem, em qual rota e se
  a causa é o buffer ou um callback demorado (nesse caso, buffer maior só esconde).
- Cada burst a mais atrasa a monitoração IN → OUT, e buffer que muda no meio da gravação desloca a estimativa usada no casamento.
- No Bluetooth o atraso vem do rádio e do fone. O buffer do app não corrige isso.

## O que coletar
Computador com `adb`, volume normal, app aberto no Palco. Salve a saída inteira, sem editar, em `.txt`:

| # | Rota | Situação | Tempo |
|---|---|---|---|
| 1 | Alto-falante | Só o Click, 120 BPM | 2 min |
| 2 | Alto-falante | Click + VS, tela acesa e depois apagada | 2 min + 2 min |
| 3 | Bluetooth `WZ-BT5.0` | Click + VS, tela acesa e depois apagada | 2 min + 2 min |
| 4 | USB ou fone com fio, se usar no palco | Click + VS com a monitoração da entrada ligada | 2 min |

- Antes de cada linha da tabela: `adb logcat -c`. Durante: `adb logcat -v time -s MetronomePerf`.
- Anote o horário de qualquer engasgo ouvido e se o aparelho estava quente.
- Campos usados na decisão: `xruns` e o aumento entre parênteses, `burst`, `buffer=atual/capacidade`, `sharing`, `perf`, `sr`, `api`,
  `rota` e `cb` (média, máximo e o aviso de 80% do burst).

## Como decidir com o log
| O log mostra | Próximo passo |
|---|---|
| Sem xruns novos | Manter 2 bursts e encerrar o item |
| Xruns subindo e `cb` máximo bem abaixo do burst | Implementar o tuner já especificado: teto de 4 bursts, travado em 2 com monitoração |
| Xruns subindo e `cb` máximo perto ou acima do burst | Achar o trabalho pesado no callback antes de mexer no buffer |
| `perf` diferente de `LowLatency` ou `sr` diferente de 48000 | Tratar a rota primeiro |

Se o tuner entrar, três condições: ajuste fora do callback, `mOutLatencyFramesEst` atualizada junto com o buffer e buffer congelado
durante a gravação. Teste nativo obrigatório para teto, trava com monitoração e estimativa.
