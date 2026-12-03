# CRONOGRAMA E ARQUITETURA — StageReaper-Mobile

## Regras Inegociáveis do Projeto
1. **Passada única por arquivo:** Fechar cada camada com escopo completo na sua respectiva etapa, respeitando a ordem de dependência. Não reabrir arquivos de etapas concluídas sem necessidade crítica.
2. **Preservação de código:** Nunca apagar funcionalidades já validadas (Joyo Momix, visor, controles existentes, assinaturas usadas por outras telas).
3. **Trava Manual vs. Auto-Sync:** Acionar `-1`, `+1` ou `TAP` desliga o Auto-Sync imediatamente e trava o BPM. O Auto-Sync atua exclusivamente sobre o VS (nunca via microfone).
4. **Entrega de arquivos:** Sempre fornecer o código completo do arquivo solicitado (ou pronto para substituir) para facilitar o upload direto pelo celular no GitHub Actions.

---

## Etapa 1 — Compilação, Assinaturas da Ponte e Prontidão Assíncrona (CONCLUÍDA — PR #1)
**Objetivo:** Alinhar assinaturas Kotlin/JNI/C++, eliminar leituras prematuras de beatmap assíncrono e tornar `seekVsToZeroPoint()` seguro e previsível.
**Arquivos (6):** `AudioEngine.h`, `jni_bridge.cpp`, `NativeAudioBridge.kt`, `StageStudioExtensions.kt`, `VideoTabScreen.kt`, `MainActivity.kt`

- [x] **AudioEngine.h:** Garantir declaração limpa dos métodos/estados consultados pela ponte e pelo relógio do VS/mapa sem alterar símbolos já usados por outras telas.
- [x] **jni_bridge.cpp:** Alinhar símbolos `extern "C"` com `external fun` do Kotlin, mantendo nomes/pacotes e expondo com segurança os estados de prontidão/análise do beatmap.
- [x] **NativeAudioBridge.kt:** Adicionar/consolidar `seekVsToZeroPoint()` com validação de biblioteca carregada, mapa pronto e limites de duração (retornando resultado explícito), além de helpers seguros (`runCatching`) para checar prontidão e ler a análise consolidada.
- [x] **StageStudioExtensions.kt:** Tratar `loadVsTrack` apenas como início de carregamento/análise; aguardar prontidão com timeout e cancelamento fora da UI thread antes de ler/exportar/salvar o mapa, sem mascarar estado pendente como concluído.
- [x] **VideoTabScreen.kt:** Manter callback `onStartClickAndVs(Boolean, Boolean)` repassando `includeVs` e `includeClick` no primeiro quadro útil, limpando estados pendentes ao parar ou sair da tela.
- [x] **MainActivity.kt:** Alinhar encaminhamento de `onStartClickAndVs`, tratar retorno de `seekVsToZeroPoint()` quando o mapa não estiver pronto, e garantir desligamento imediato do Auto-Sync ao acionar `-1`, `+1` ou `TAP`.

---

## Etapa 2 — Filtro Anti-Ruído, Mapa Canônico, Candidatos (0.5×/2×/1.5×) e Pontuação (CONCLUÍDA — PR #2)
**Objetivo:** Aplicar filtro anti-ruído inicial, padronizar unidades (48 kHz) e persistência, incluir relação 1.5× junto de 0.5× e 2× na análise offline e calcular aderência, estabilidade e confiança sem pesar o callback do Oboe.
**Arquivos (3):** `SmartBeatFlywheel.hpp`, `AudioEngine.cpp`, `StageModels.kt`

- [x] **SmartBeatFlywheel.hpp:**
  - Aplicar filtro anti-ruído / piso de sinal para ignorar estática, chiado, encoder padding e silêncio inicial antes de marcar o primeiro som útil ou o Tempo 1.
  - Avaliar candidatos de BPM cobrindo metade (`0.5×`), dobro (`2×`) e `1.5×` (resolvendo ambiguidades como ~103,4 vs. ~155,1 BPM), usando variação de dinâmica e relações de subdivisão como apoio.
  - Calcular porcentagem de aderência, estabilidade (consistência entre 1ª e 2ª metade) e confiança; separar primeiro som audível, grade e Tempo 1 (downbeat); exigir evidência persistente antes de assumir mudança de BPM ou compasso (`3/4`, `4/4`, `6/8`).
- [x] **AudioEngine.cpp:**
  - Manter callback do Oboe livre de bloqueios, alocações e análise pesada, publicando o mapa pronto de forma thread-safe.
  - Ancorar avanço do clique na contagem real de samples do VS com compensação exata do Count-In, tratando seek, pausa, loop, taxa de reprodução e retorno do segundo plano sem troca silenciosa de relógio e respeitando trava manual (`-1`, `+1`, `TAP`).
- [x] **StageModels.kt:**
  - Padronizar payload/modelo versionado do beatmap (samples a 48 kHz, BPM, compasso, subdivisões, Tempo 1, candidatos com porcentagens e confiança) e separar detecção automática de edições manuais do usuário, vinculado ao fingerprint da faixa.

---

## Etapa 3 — Escolha de Mapa, Linha do Tempo do Downbeat, Persistência e Gravação (EM ANDAMENTO)
**Objetivo:** Fechar controle manual (escolher mapa candidato pela porcentagem e posicionar Tempo 1 na linha do tempo), salvar/reabrir mapa revisado sem sobrescrever e alinhar fluxo de VS, Count-In, Joyo Momix e gravação.
**Arquivos (4):** `StageAudioService.kt`, `MainActivity.kt`, `StagePalcoScreen.kt` (painel de revisão do mapa no Palco), `VideoTabScreen.kt`

- [ ] **StageAudioService.kt:** Manter timeline do VS, Count-In, seek, pausa, loop e retorno do segundo plano sincronizados com o motor nativo e sem conflito com a gravação.
- [ ] **MainActivity.kt:** Expor seleção do mapa candidato (com porcentagens de aderência/estabilidade e aviso de baixa confiança), linha do tempo para ajuste do Tempo 1 (sem alterar BPM escolhido) e persistência da revisão por faixa sem sobrescrever correções manuais.
- [ ] **VideoTabScreen.kt:** Consolidar sincronismo de Input, VS, Click e Count-In no início/parada da gravação de vídeo e áudio com Joyo Momix, mantendo visor e controles validados.
