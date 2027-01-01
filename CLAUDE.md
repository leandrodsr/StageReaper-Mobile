# CLAUDE.md — regras permanentes do StageReaper-Mobile

App Android de palco e estudo (Kotlin/Jetpack Compose + motor C++ Oboe + ONNX Runtime + alphaTab), alvo Galaxy S25
(`arm64-v8a`). Leia isto antes de qualquer plano ou edição.

## 1. Fonte da verdade
- O **GitHub** (`leandrodsr/StageReaper-Mobile`) é a única fonte da verdade: código, docs, Releases e assets.
  Memória de conversa ou resumo nunca vale mais que o repositório.

## 2. Regra Zero (antes de propor plano ou editar)
Ler, nesta ordem:
1. `README.md`
2. `CRONOGRAMA_V7_ESTUDIO.md` (raiz — grafia exata)
3. `MANUAL_STAGEREAPER.md` (raiz)
4. O último relatório em `docs/` (hoje `docs/AUDIT_LATENCIA_V78B2.md` e `docs/RELEASE_V781.md`)

### 2.1 Semáforo e diário (obrigatório em toda rodada)
- **Antes de editar código:** ler também o bloco **SEMÁFORO ATUAL**, no topo do `CRONOGRAMA_V7_ESTUDIO.md`, e o último bloco de
  `docs/VALIDACOES_V7_8.md` (Acertos, Erros, Pendentes reais, Próximo portão).
- **No último commit de toda rodada:** atualizar o `CRONOGRAMA_V7_ESTUDIO.md`, o `docs/VALIDACOES_V7_8.md` (os 4 grupos) e a
  tabela medida do dex-guard. Registrar a medida nova nunca autoriza subir teto nem mexer na baseline.
- **Não abrir etapa nova** enquanto houver bug **P0 ou P1** aberto no portão atual.
- **Nunca marcar `✅ Validado S25`** sem confirmação explícita do Leandro. CI verde é, no máximo, `🧪 Em PR (aguarda S25)`.
- Só existem 4 status: `✅ Validado S25`, `🧪 Em PR (aguarda S25)`, `🔧 Bug/ajuste aberto` e `⏳ Bloqueado`.

### 2.2 Documentos vivos e históricos (regra permanente, 30/12/2026)
Atualização em **2 tempos**:
1. **Enquanto o PR aguarda teste no S25:** mexer só no mínimo, o **SEMÁFORO ATUAL** do `CRONOGRAMA_V7_ESTUDIO.md` e o
   `docs/VALIDACOES_V7_8.md` (com a tabela do dex-guard).
2. **Depois do alvará de ok do usuário no S25 e do merge na `main`:** por padrão, sem precisar pedir, atualizar **TODOS os
   documentos vivos** num PR curto só de docs: `CLAUDE.md`, `CRONOGRAMA_V7_ESTUDIO.md`, `docs/VALIDACOES_V7_8.md`,
   `MANUAL_STAGEREAPER.md`, `README.md` e qualquer doc técnico ou de auditoria ativo (hoje `docs/AUDIT_LATENCIA_V78B2.md`).
   Eles têm de refletir estado real, commits, dex-guard, pendências e próximo portão, e concordar entre si. O merge desse PR
   também pede aval.
- **NUNCA** reescrever docs históricos/congelados: `docs/RELEASE_V77.md`, `docs/RELEASE_V78.md`, `docs/AUDIT_V77.md` e
  `docs/HISTORICO_V7_0_A_V7_6.md`.
- **NUNCA** marcar `✅ Validado S25` sem confirmação explícita do usuário.

## 3. Invioláveis de produto
- **Vínculo manual Setlist ↔ VS**: nada de auto-link. O VS de uma música só muda quando o usuário vincula.
- **Não mexer** em C++ (`app/src/main/cpp/*`), modelos/algoritmos de IA e transcrição (ADTOF, Beat This!,
  MuScriptor, Demucs, PESTO, RMVPE, `SmartBeatFlywheel`, `VsStretcher`…), versão do `onnxruntime-android` ou do
  `alphaTab` **sem aval explícito** na rodada. Hoje: `onnxruntime` 1.22.0, alphaTab 1.8.4 com a parte nativa `alphaSkia-android` fixada
  em 3.5.147, e Oboe 1.9.3.
- **Vídeo só com Camera2** (`StageVideoEngine.kt`).
- **`targetSdk 36` (ponta a ponta obrigatório):** diálogo com `usePlatformDefaultWidth = false` usa `StageDialog`
  (`StageEdgeToEdge.kt`), senão o fim fica cortado. O predictive back fica desligado no manifesto enquanto o Compose for o 1.6: os menus
  suspensos dele só fecham pela tecla Voltar.
- Nenhum áudio protegido por direitos no repositório.

## 4. Dex-guard (tetos de TRABALHO — nunca subir)
Estes tetos são **mais rígidos** que `tools/ci/dex_baseline.txt` e valem mesmo quando o CI aceitaria mais:

| Método | Teto de trabalho | Baseline do CI |
|---|---|---|
| `StudioTranscribePanelKt$StudioTranscribeDialog$3$1` | **129/7948 (intocado)** | 130/7954 |
| `MainActivityKt.StageReaperApp` | 241/15173 | 241/15185 |
| `StagePalcoScreenKt.PalcoTab` | 157/3131 | 157/4670 |
| `VideoTabScreenKt.VideoTabScreen` | 171/9713 | 171/9713 |
| `StudioTranscriber$run$2` | 73/11762 | 86/12586 |
| Dívida conhecida | 27/27 | 27/27 |

- Método fora da dívida: ≤ 120 registradores / 3500 instruções.
- Estourou? **Extraia helpers** (funções/composables curtos, slots `@Composable`). Nunca aumente teto ou baseline.

## 5. Revisão ativa
- **No escopo da rodada** (arquivos tocados, UI/layout, null-safety, lifecycle, warnings Kotlin com `-Werror`,
  regressões de teste): corrigir na hora, **em commit próprio + teste JVM de regressão**.
- **Fora do escopo** (C++/motor, IA/transcrição, `StudioTranscribeDialog$3$1`, vínculo Setlist ↔ VS, mudança
  arquitetural arriscada): **só reportar** com `arquivo:linha`, risco e sugestão.

## 6. Honestidade
- Nunca dizer que algo foi testado no S25 sem o usuário ter testado. Testes do Claude = JVM, nativos e CI.
- Pendência adiada **nunca** vira "OK" (ex.: *A Vila* em Personalizado está **pendente**, adiada por calor).
- Nunca simular upload, tag ou Release; se a permissão faltar, dizer exatamente o que faltou.

## 7. Git, tags e Releases
- Sem merge, tag ou Release sem confirmação explícita do usuário na rodada. Nunca force-push; nunca reescrever
  commit já enviado (usar commit de correção).
- Tags: `V` maiúsculo + `X.Y` ou `X.Y.Z`, igual a `stagereaper.versionName` em `gradle.properties`. Existem `V7.0`…`V7.4`, `V7.7`,
  `V7.8` e `V7.8.1`. `versionCode` = maior × 10000 + menor × 100 + patch (7.8.1 = 70801); nunca voltar à fórmula antiga.
  `V7.5` (`8054799`) foi concluída sem Release própria e não terá tag retroativa; `V7.6` nunca foi versão pública.
  Assets: `models-vN` / `soundfonts-vN`.
- Commits com trailers `Co-Authored-By` e `Claude-Session`.

## 8. Testes e CI
- Nativos (host): `for t in app/src/test/cpp/*_test.cpp; do g++ -std=c++17 -O2 -Wall -Wextra -Werror -Iapp/src/main/cpp -isystem app/src/main/cpp/third_party "$t" -o /tmp/t && /tmp/t; done`
- Motor (host, `tools/beatmap-lab`): `engine_sim.cpp`; estresse com ASan e TSan (`tsan.supp`).
- **16 KB:** o `build.yml` roda `zipalign -P 16` e `tools/ci/check_16kb.py` no debug e no release, sem exceções, e exige exatamente as 6
  `.so` da lista `LIBS`. Lib nativa nova derruba o build até ser revista e entrar na lista; nunca afrouxar a regra.
- JVM e dex-guard só no CI: dispatch de `.github/workflows/build.yml` na branch; o artefato é `StageReaper-S25-APK`.

## 9. Relatório obrigatório ao final de toda entrega (7 tópicos)
1. **Resumo & Branch**
2. **Commits** (1 linha por commit, hash curto)
3. **Bugs extras** — (a) corrigidos (`arquivo:linha`, causa, commit, teste) e (b) fora do escopo / só reportados
4. **Dex-guard** — agora / teto dos métodos vigiados, confirmando que nenhum teto subiu
5. **Testes & Build** — totais JVM e nativos (citando os novos), Run ID e APK ID
6. **Checklist no S25** — passos curtos para o usuário validar
7. **Pendências & riscos**

Responder em português, curto e objetivo.
