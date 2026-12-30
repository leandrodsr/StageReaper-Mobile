# StageReaper V7.8

> **Status:** validada no Galaxy S25 pelo Leandro em 29/12/2026 (PRs #22 a #35).
> **Build validado no aparelho:** Run `52558407881`, APK `18161008445`. Código na `main` em `33b210d`.
> **Testes:** 542 JVM e 14 nativos. **Fallback:** Release V7.7, mantida.

## Novidades desde a V7.7
- **Palco e tela de bloqueio:** o transporte não depende mais da tela acesa. Click e `►|` do bloqueio seguem as regras do app.
  Aviso de atraso com saída Bluetooth.
- **Modo show e ✓ Pronto para o show:** trava nos botões destrutivos e checagem de arquivos, mapa, espaço, bateria e Bluetooth.
- **Setlist:** duração total, nota curta por música, desfazer, `► Palco`, barra fixa da prévia do Spotify, pílulas de seção e
  exportação em PDF ou texto.
- **♪ Música:** ajustes por música (BPM, compasso, contagem, cor) com o valor original ao lado.
- **Mixer:** faders em blocos ou lista, e desfazer no reset.
- **Cifra:** quebra na largura da tela com o acorde preso à sílaba; tom e capo salvos por música.
- **Partitura:** Pauta+TAB, Só TAB ou Só Pauta; em linha ou página; quatro tamanhos; copiar, colar e desfazer nota e compasso.
- **Estúdio:** ajuste da grade do VS, seções com nome e Restaurar original da IA.
- **Gravar:** FONTES e REC na primeira tela, lista de uma linha e nome editável, sem renomear o arquivo.
- **Acessibilidade:** TalkBack básico no Palco, no Setlist e no Spotify.
- **App menor:** o APK caiu de 96 MB para cerca de 64 MB.

## Correções
- O Click para junto com qualquer VS, vinculado ou avulso.
- Religar o Click com o VS tocando não refaz a contagem nem recomeça o VS.
- Player e Cifra mostram o mesmo compasso; na Partitura, `c. 49 · ♪ 50` explica a diferença da anacruse.
- Salvar o nome de uma gravação não a vincula sozinha a uma música, e renomear não apaga o vínculo.
- Apagar um pacote de SoundFont não leva junto o `.sf2` importado.
- Apagar a partitura mantém a sincronia da cifra.

## Limitações conhecidas
- O reteste a frio de *A Vila* no perfil Personalizado fica para o Passo 7 (ONNX). A V7.8 mantém o `onnxruntime` 1.22.0.
- `MetronomePerf` e `AlphaTabPerf`: ok no uso do S25, mas log bruto ainda não anexado ao repositório.
- No fim natural da música, o Click para mesmo com o Sync Link desligado.
- Copiar nota não leva técnicas como bend e slide; copiar compasso leva.

## Dex-guard
| Método | V7.8 | Teto de trabalho |
|---|---|---|
| `StudioTranscribeDialog$3$1` | 129/7948 | 129/7948 |
| `StageReaperApp` | 135/8117 | 241/15173 |
| `PalcoTab` | 146/2955 | 157/3131 |
| `VideoTabScreen` | 85/4241 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 73/11762 |
| Dívida conhecida | 24 | 27 |
