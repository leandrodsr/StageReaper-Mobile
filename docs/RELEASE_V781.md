# StageReaper V7.8.1

> **Status:** validada no Galaxy S25 pelo Leandro em 31/12/2026, atualizando por cima da V7.8 (Passo 6 validado em 30/12/2026).
> **Release:** tag em `35c95ef`, `versionCode` 70801, `release.yml` Run `52983179432`.
> **APK:** 64.763.940 bytes, SHA-256 `127a34c6ab6279e755d6d2002fbba2e6bdf2129064e00ed377f6f795eb7c8aac`.
> **Testes:** 571 JVM e 17 nativos. **Fallback:** Releases V7.8 e V7.7, mantidas.

## Novidades desde a V7.8
- **Fim natural da música:** o app reconhece quando o VS chega sozinho ao fim.
- **Ao terminar: Carregar próxima:** em **Ajustes** do Palco. A próxima música do Setlist abre parada em 0:00. O padrão continua sendo
  **Parar**, e o vínculo Setlist ↔ VS segue manual.
- **Click no fim da música:** com o Sync Link ligado, para junto com o VS. Desligado, continua tocando sem perder o tempo e, com
  **Carregar próxima**, passa para o BPM da próxima música.
- **Fade ao pausar:** `0 s`, `0,5 s` (padrão), `1 s` ou `2 s`, em **Ajustes** no Palco, com uma escolha para o Palco e outra para o
  Estúdio. Também dá para mudar só uma música, em **♪ Música**. Tocar de novo durante o fade retoma a música sem contagem. A escolha
  vai no backup.

## Correções
- Loop marcado até o fim da faixa volta ao início em vez de encerrar a música.
- Desligar o Click no meio da contagem não faz mais o VS começar sozinho quando o Click é religado.
- VS com arquivo vazio não deixa mais o VS da música anterior carregado.

## Auditoria de latência
- A saída de áudio foi revisada no código, sem mudar nenhuma constante. O ajuste automático de latência (`LatencyTuner`) espera o log
  bruto do `MetronomePerf` no S25.

## Limitações conhecidas
- Pausar durante uma gravação leva o fade para o arquivo gravado.
- O reteste a frio de *A Vila* no perfil Personalizado continua pendente e fica para o Passo 7 (ONNX). O `onnxruntime` segue na 1.22.0.
- Copiar nota não leva técnicas como bend e slide; copiar compasso leva.

## Numeração
- `versionCode` = maior × 10000 + menor × 100 + patch (7.8.1 = 70801, 7.9 = 70900). Até a V7.8 era maior × 100 + menor (708).

## Dex-guard
| Método | V7.8.1 | Teto de trabalho |
|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 27 |

## Próximo portão
Passo 8 (`7.8b-4`: páginas de 16 KB e `targetSdk 36`), em rodada própria.
