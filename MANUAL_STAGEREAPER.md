# Manual Oficial do StageReaper Console

> Metrônomo, player de VS, mixer de entrada, afinador, gravador WAV, câmera de palco e um Estúdio offline de partitura, TAB, cifra e transcrição num só aplicativo Android. Este manual também está embutido no app (Perfil → **Manual Oficial do StageReaper**) e funciona sem internet.

Versão do manual: 7.7 (app V7.7 — 24/12/2026: onda azul/ciano, botão `|◄` voltar ao início, mini player novo, Setlist compacto com Spotify `Só sel. | Prévia | App`, Afinador sem cortes em pé e deitado, controles na tela de bloqueio), com os ajustes da v7.8a na tela de bloqueio. O manual embutido no app é este mesmo texto. Os números de desempenho citados foram medidos num celular de referência (Galaxy S25); o app funciona em qualquer celular ou tablet Android 64-bit.

---

## 1. Apresentação e Arquitetura

### O que é o StageReaper
O StageReaper Console é uma central de palco para o músico que toca com **VS** (backing track) e **click**. Ele toca o VS e o metrônomo em perfeita sincronia, manda cada um para um lado do cabo (L/R), grava a sua entrada em WAV e filma o ensaio ou o show já com o áudio da mesa. Tudo roda no celular, sem computador.

### Filosofia de operação ao vivo
- **Pulso estável por padrão:** o click sai sempre em **semínima (1x)**. Colcheia, tercina e semicolcheia só entram quando você escolhe.
- **Nada é inventado:** músicas novas do Setlist entram com `-- BPM`, sem compasso e sem tom. Só aparece o que você digitou ou o que veio de um `.beatmap` confiável.
- **Vínculo sempre manual:** tocar um VS no Palco nunca altera a música do Setlist. O vínculo é feito apenas pelo botão **Vincular VS** no editor da música.
- **Segurança em primeiro lugar:** se o cabo USB ou o fone for desconectado, o VS e o click param sozinhos para não estourar no PA.
- **Correção manual estilo REAPER simplificado:** a detecção automática sugere BPM, compasso e Tempo 1; você confirma, ajusta em milissegundos e salva o mapa junto da música.

### Especificações do motor de áudio nativo
| Item | Especificação |
| :--- | :--- |
| Motor | C++ com Google Oboe (AAudio), modo Low Latency |
| Saída | 48 kHz, estéreo, ponto flutuante de 32 bits (float), buffer de 2 bursts |
| Entrada | 48 kHz, 16 bits, preset *Unprocessed* (sem processamento do Android); se o aparelho não suportar, usa *Generic* |
| Relógios | 4 relógios isolados no callback: click, VS, mapa de batidas e gravação |
| Click | BPM de 30 a 300, sempre medido em semínimas; acento no tempo 1 |
| Mapa do VS | arquivo `.beatmap` versão 5 (BPM em semínimas, Tempo 1, compassos, batidas a 48 kHz); faixa de análise de 45 a 240 BPM |
| Gravação | WAV PCM 16 bits, 48 kHz, estéreo (L/R) ou mono, com anel sem trava de ~1 milhão de amostras |
| Latência USB | ida-e-volta medida pelos timestamps do Oboe + ajuste fino manual de ±250 ms |
| Vídeo | 1080p a 60 fps (Reels) ou 30 fps (Show 2h), H.264 ou HEVC, áudio AAC alinhado ao primeiro quadro |

### Como o sincronismo funciona
1. Ao importar um VS, o analisador offline (SmartBeatFlywheel) faz 3 passadas: varredura de ataques em 3 bandas (graves 40–150 Hz, médios 250 Hz–1,5 kHz, agudos 3–8 kHz), prova real do BPM (evita tocar no dobro ou na metade) e detecção de compasso (4/4, 3/4, 6/8) com o Tempo 1.
2. O resultado vira o mapa `.beatmap`, guardado ao lado do áudio. Na próxima vez, o mapa é carregado na hora.
3. No Play, o click é ancorado no Tempo 1 do VS. Com mapa variável (banda ao vivo), o click acompanha as pequenas variações de andamento.

---

## 2. Guia Rápido de Palco e Roteamento de Hardware

### Ligando só no celular
1. Abra o app e toque em **OUT** no cabeçalho até aparecer `OUT:ON`.
2. Importe um VS na aba **Palco** (**+ Importar**).
3. Toque em **TOCAR VS**. Com **Link Click: ON**, o click entra junto no Tempo 1.
4. Para ouvir no fone, use um fone com fio ou um adaptador USB-C → P2. Bluetooth tem atraso alto e não é recomendado para tocar com click. Com a saída em Bluetooth, o Palco mostra o aviso **Saída Bluetooth: atraso alto**; toque nele para dispensar até a próxima conexão.

### Interface USB plug-and-play
1. Ligue a interface na porta USB-C do celular (cabo OTG ou USB-C direto).
2. O Android reconhece sozinho (*class compliant*): o cabeçalho troca `INTERNO` por **USB** e aparece o aviso "Interface USB conectada" com o nome que a própria interface informa (ou o apelido que você deu em Perfil → **Meu Equipamento / Setup**).
3. Toque em **IN** para ligar a entrada. O rótulo mostra `IN:<nome da interface>` e o medidor **SINAL** começa a se mexer.
4. No Mixer, escolha o preset **Direto (Interface USB)** (sinal limpo, só o limiter de proteção).
5. Toque no botão **USB/INTERNO** do cabeçalho para ver o status do hardware e reescanear, se precisar.

> Dica: se a interface tiver chave de *loopback*, desligue-a ao gravar com VS + Click, para não gravar o retorno do próprio celular duas vezes.

### Mesa de som (Saída Principal / Mesa L-R)
Muitas mesas digitais não funcionam como interface de áudio USB para o celular (a porta USB grava em pendrive). Nesses casos a ligação é por cabo:
1. Saída do celular (USB-C → P2) para um cabo **Y P2 estéreo → 2 × P10** (ou 2 × XLR com DI).
2. Ponta **L** em um canal de linha da mesa; ponta **R** em outro canal.
3. Na mesa, mande o canal do VS para o **Main/PA** e o canal do Click **somente para o auxiliar do in-ear** (nunca para o PA).
4. Para gravar o som da mesa no app, ligue uma saída Aux/Bus da mesa a uma interface USB conectada ao celular e ative **IN**.

### Roteamento clássico de palco / In-Ear
| Lado do cabo | O que sai | Para onde vai |
| :--- | :--- | :--- |
| **L** (esquerdo) | VS (backing track) | Mesa → PA / retorno da banda |
| **R** (direito) | Click (metrônomo) | Fone do baterista / in-ear |

Como configurar:
1. Aba **Mixer** → **Canal VS:** escolha `L`.
2. Aba **Mixer** → **Canal Click:** escolha `R`.
3. O mesmo seletor aparece no Palco (**Saída VS:** e **Saída Click:** em **Ajustes do Click**).
4. Use `L+R` para ouvir tudo nos dois lados (ensaio no fone) e `Mudo` para cortar um deles.

---

## 3. Cabeçalho Global e Monitoramento

O cabeçalho fica no topo de todas as abas, em retrato e em paisagem.

### Seleção de banda e Perfil
- **Nome da banda:** toque para abrir **Minhas Bandas** — criar banda, trocar de banda, logo e playlist do Spotify da banda. Cada banda tem seu setlist, seus VS e suas configurações de click/mixer.
- **Avatar / nome:** abre **Perfil & Backup Completo** (foto, nome, instrumento, notas de afinação, **Meu Equipamento / Setup**, abertura animada, atualizações, backup e este manual).
- **Meu Equipamento / Setup (v7.1):** cada integrante descreve o próprio kit — apelido do aparelho, apelido da interface USB (vazio = o nome que a interface informa), Saída Principal / Mesa L-R, monitoramento, função na banda e observações. Mostra também o que está conectado agora. Vai no backup .JSON e .ZIP.
- **Monitor de Hardware (HUD):** chave em Perfil & Backup Completo (ou no botão **Ligar monitor** da pílula **°C** do cabeçalho). Ligado, a pílula de temperatura do cabeçalho mostra, ao toque, a RAM real do app (nativa + JVM) contra a RAM do aparelho e a CPU usada pelo app, a cada 1,5 s. **Cápsula solta** coloca essas leituras numa cápsula que você arrasta para qualquer ponto da tela (toque duplo a recolhe). Desligado, não gasta CPU.
- **Ícone de paleta:** abre **Personalização Visual** (skins e estilo de canto).

### Cadastro universal (v7.5)
Os nomes que você cadastra em **Perfil → Meu Equipamento / Setup** (aparelho, interface USB, mesa) e o nome do Perfil e da banda aparecem em todo o app — cabeçalho, Mixer, Gravar, Vídeo e relatórios do Estúdio. Nada de "Mic do aparelho" ou "Interface USB" quando há um nome cadastrado. Sem apelido, o app usa o nome que o Android informa (ex.: o modelo do celular). A identidade é a mesma em retrato e paisagem: **`TH • Thriller ▾`** para a banda e **`LR • Leandro ▾`** para o perfil.

### Barra de monitoramento (v7.5: uma barra só)
| Botão / indicador | Função |
| :--- | :--- |
| **IN: \<nome\>** | (canto esquerdo) Toque abre o submenu: ligar/desligar a entrada e Hardware e latência. Mostra a fonte cadastrada: **`IN: Samsung S25`** (microfone do aparelho) ou **`IN: Joyo Momix`** (interface USB). `IN: OFF` = desligada; `⚠` = o Android não abriu a entrada. |
| **Medidor de pico** | Faixa própria de 12 dp na largura inteira, logo abaixo da linha IN · OUT · Tela · °C (em pé e deitado), em dBFS de −48 a 0. **Verde** de −48 a −12 dB (sinal limpo), **âmbar** de −12 a −3 dB (atenção ao headroom), **vermelho** acima de −3 dB (saturação). Uma marca branca segura o pico por 1,5 s e desce devagar. Leitura numérica fixa (`-14 dB`, `-3 dB`). |
| **LED CLIP** | Acende em vermelho quando o sinal chega a −0,5 dBFS e fica aceso 4 s (`CLIP!`), como o LED da interface. Toque nele para apagar. Abaixe o ganho na interface/mesa. |
| **OUT: \<nome curto\>** | (centro) Só o nome curto do destino: **`OUT: S25`**, **`OUT: Momix`**. Os canais (`LR`, `L=VS / R=Click`) ficam no painel. Toque para abrir o painel **Roteamento de áudio** (abre inteiro e rola, em pé e deitado): canal do VS e do Click (`L`, `R`, `L+R`, `Mudo`), atalhos **Estéreo (LR)** e **L=VS / R=Click**, **Saída ligada / MUDA** e **Hardware e latência**. `OUT: MUDO` = saída silenciada. |
| **Tela** | (centro, ao lado do OUT) Toque abre o submenu **Tela sempre acesa: ON/OFF** (recomendado ON no palco). |
| **°C** | Temperatura da bateria (âmbar a partir de 40 °C, vermelho a partir de 45 °C). Toque para ver RAM e CPU (liga o Monitor de Hardware) ou soltar a cápsula na tela. |
| **Sair** | (paisagem; em retrato fica na linha da banda) Para o áudio, encerra o serviço em segundo plano e fecha o app. |

A linha de hardware tem 3 zonas: **IN** no canto esquerdo, **OUT** e **Tela** no centro e a **temperatura** no canto direito. A faixa do medidor fica logo abaixo. Em pé, a linha da banda, da música, 🎨, do perfil e **Sair** continua acima. Deitado, a mesma linha de identidade (banda, 🎨, perfil, Sair) vem primeiro.

### Modo show (v7.8)
Trava contra toque acidental durante a apresentação. **Ligar:** Palco → Cockpit → **✓ Show** → **Ligar Modo show**, ou menu do Perfil. **Destravar:** toque 2 vezes no **🔒** do topo (em até 3 s), ou nos mesmos lugares.
- **Travado:** excluir VS, banda, música, gravação, vídeo, partitura, cifra, pista ou pacote; restaurar backup; mudar o mapa; trocar preset e **Zerar EQ**. O app avisa em vez de executar.
- **Livre:** Play, Click, TAP, BPM, faders, roteamento, loops, letra e troca de música.
- Fica salvo: se o app reabrir no meio do show, volta travado.

### Barra de abas
Sete abas: **Palco**, **Mixer**, **Setlist**, **Afinador**, **Gravar**, **Vídeo** e **Estúdio**. Com o celular em pé, a barra fica embaixo; com o celular deitado e em tablets, ela vira uma **barra lateral** à esquerda (mais altura útil para palco, mixer e partitura). Em paisagem, as telas se dividem em 2 painéis lado a lado.

---

## 4. Aba Palco

### Organização (v7.5): 5 sub-abas fixas
O Palco tem a sua própria barra de sub-abas, no mesmo desenho da barra do app: **Cockpit**, **Letra**, **Loops**, **Mapa** e **VS**.
- **Em pé:** a barra fica logo acima da barra do app (Palco | Mixer | …).
- **Deitado:** vira um trilho vertical de ~68 dp colado à direita do trilho do app, e a sub-aba ativa ocupa todo o resto da largura.
- **Cockpit em pé:** anel de BPM entre `−1 / ÷2` e `+1 / ×2`, música + barra do VS (`c. X/Y`), **TAP · CLICK · TOCAR VS**, **Vol. Click** e **Vol. VS** lado a lado, **Ajustes**.
- **Cockpit deitado:** 2 zonas largas.
  - Esquerda (~44%): o anel com os passos.
  - Direita (~56%): música + progresso, **TAP · CLICK · TOCAR VS**, os dois faders e **Ajustes** (rola só se faltar espaço).
- **Letra, Loops, Mapa e VS:** usam a largura inteira. No rodapé fica o **mini player** (V7.7): nome da música em destaque, `170 BPM • c. 55/155` logo abaixo e uma barra fina de progresso (toque ou arraste para saltar; deitado mostra também `mm:ss / mm:ss`). À direita, três botões redondos: **`|◄`** (voltar ao início), **CLICK** (anel verde quando ligado) e **▶ / ❚❚** ciano do VS.
- Com o mapa pedindo revisão, **Mapa** fica âmbar com `!` (nunca abre sozinha).

### Seções da música (v7.8d)
Só no **Cockpit em pé**: pílulas com as seções da música, a posição em `c. 49.3` (compasso.tempo) e **Próxima seção em N compassos**. Os nomes vêm, nesta ordem, das seções que você marcou em **Mapa → Ajustar grade** (v7.8.5-2), das linhas `[Refrão]` da letra sincronizada ou das trocas de compasso do mapa. Sem mapa nem seções, nada aparece.

### Ao terminar a música (v7.8b-2)
Em **Ajustes** do Cockpit: **Parar** (padrão) ou **Carregar próxima**. A escolha fica salva.
- **Carregar próxima:** quando o VS chega sozinho ao fim, a próxima música do Setlist abre **parada em 0:00**, como se você tocasse nela. A ordem é a mesma do **`►|`** (a busca só conta enquanto estiver ativa).
- **Próxima sem VS:** a música abre só com o Click e o app avisa. Nenhum vínculo é criado ou trocado.
- **Não carrega:** se você pausou, parou ou saltou, na última música, gravando, no Estúdio, no **Ajustar grade** nem com um VS avulso.
- **Click no fim da música:** com o **Link Click** ligado, para junto com o VS. Desligado, o Click continua, e com **Carregar próxima** passa para o BPM da próxima.

### Fade ao pausar (v7.8b-2)
Ao **Pausar** (Palco, mini player, Estúdio ou tela de bloqueio), o VS abaixa aos poucos em vez de cortar. O volume que você ajustou não muda.
- **Onde escolher:** Palco → Cockpit → **Ajustes** → **FADE AO PAUSAR**. Há uma linha para o **Palco** e outra para o **Estúdio**: `0 s`, `0,5 s` (padrão), `1 s` ou `2 s`. Nas outras abas vale a do Palco.
- **Só para uma música:** Palco → **♪ Música** → **Fade ao pausar**. A escolha vale nos dois modos; **Padrão** volta a seguir os Ajustes. Com um VS avulso, vale o modo.
- **`0 s`:** corte seco, com uma micro-rampa de 5 milésimos de segundo só para não estalar.
- **2º toque durante o fade:** a música volta suave de onde está, sem contagem.
- **Click:** não entra no fade. Com o **Link Click** (Sync Link) ligado ele para na hora; desligado, segue tocando.
- **Gravando:** se você pausar no meio de uma gravação, o fade também entra nela.
- **Mudou a duração durante um fade?** Vale a partir da próxima pausa. A música fica pausada onde o som acabou.
- **Na hora, sem fade:** **Parar** da tela de bloqueio, trocar de música, saltar durante o fade, parar a gravação, cabo desconectado e o SYNTH sem VS.
- As escolhas entram no **Backup .ZIP**. Um backup antigo volta com `0,5 s` e **Padrão**.

### Anel de BPM
- Um segmento por tempo do compasso (4 em `4/4`, 7 em `7/8`, 4 em `12/8` sentido em 4).
- **Tempo 1:** o anel acende forte na cor da skin e vai apagando suave até o próximo tempo.
- **Tempos 2..N:** os segmentos acendem em sequência.
- **Virada de compasso:** uma onda fecha o anel no último tempo.
- **Âmbar (pré-virada):** com o VS tocando, o anel fica âmbar no compasso anterior a uma troca de fórmula (ex.: `4/4 → 7/8`) ou de seção (simples ↔ composto) do mapa.
- O centro mostra o BPM grande e `4/4 • c. 49/155`. Toque para digitar o BPM exato.
- As cores seguem a skin escolhida em **🎨**.

### Botão `|◄` — voltar ao início (V7.7)
O mesmo botão, com a mesma regra, aparece no Cockpit (canto direito da linha do título do VS), no mini player, no Estúdio (à esquerda do Play), em Gravar e em Vídeo:
- **Tocando:** VS, Click e compasso voltam para `0:00` / `c. 1` e **continuam tocando**.
- **Parado ou pausado:** só a agulha vai para `0:00` / `c. 1`; nenhum som dispara sozinho.
- **Só o Click tocando:** o Click recomeça do tempo 1.
- **Durante a contagem (Count-In):** o botão fica apagado e não faz nada, para não cancelar a entrada do VS.
- No Estúdio o cursor da partitura volta junto para o compasso 1.

### Onda do Cockpit (V7.7)
A barra do VS é uma onda de barras finas em **azul/ciano**: o trecho já tocado vai do azul escuro ao ciano, o que falta fica em ardósia, e a agulha é branca com halo ciano. Tocando, as barras em volta da agulha pulsam com o som; parado, nada se mexe (sem gasto de bateria).

### Cockpit: botões e gaveta
- **♪ Música (v7.8):** ajustes só da música aberta, com **Efetivo × Original** e **↺** para restaurar: BPM (`−1`, `TAP`, `+1`), compasso, Count-in, **Fade ao pausar** e cor no Setlist. Com mapa confiável no VS, o BPM é sempre o do mapa. Os ajustes vão no backup; o vínculo com o VS não muda por aqui.
- **✓ Show (v7.8):** **Pronto para o show** confere arquivos, mapas, espaço, bateria, saída Bluetooth e notificações. Só informa, não bloqueia nada.
- **BPM:** `÷2`, `−1`, `+1`, `×2` (mínimo de 48 dp, sem cortar o dígito). Ajuste manual desliga o Auto-Sync e trava o BPM.
- **Barra do VS:** nome do VS, posição (arraste para saltar), tempo e **compasso atual `c. X/Y`**.
- **TAP · CLICK · TOCAR VS:** só **CLICK** e **TOCAR VS** são preenchidos (disparos ao vivo). Eles pulsam no Tempo 1 e vibram firme no toque; um 2º toque em menos de 350 ms é ignorado. **TAP:** 4 toques ou mais definem o BPM.
- **Ajustes ▾:** gaveta com o resumo do que está ligado (`Sub 1x • Acento ON • Count-In • Link Click`):
  - **Sub** (1x padrão; 2x/3x/4x só quando você toca; carregar um VS volta para 1x);
  - **Acento 1**, **Virada Composta** e **Saída Click**;
  - **Count-In** e **Link Click**;
  - **Andamento:** **Auto-Sync**, **Banda** do filtro, **Det** e **Compasso**.

### Letra
- **Rolagem Auto: ON / OFF** (no topo da Letra; vem ligada e fica salva). Ligada, o verso cantado vai para o meio da tela a cada troca, e você vê os próximos logo abaixo.
- **Com VS:** o verso segue o tempo do VS. **Só com o Click:** segue o compasso e o tempo do metrônomo convertidos pelo BPM e pela fórmula de compasso, contando do compasso 1.
- **Arrastar com o dedo** pausa a rolagem por 3 s depois que você solta; ela volta sozinha sem desligar o botão.
- **OFF:** navegação livre.
- Em qualquer modo, tocar num verso salta o VS até ele.
- Letra sem tempos (texto livre) acompanha pela proporção da música só com VS. Só com o Click não há como saber a linha.

### Loops & Cues
Uma grade só, sem pads repetidos: **LOOP 1 | 2 | 4 | 8 comp.** (pelo compasso atual do mapa), **Hot Cues A+ | B+ | C+ | D+** (toque para marcar; toque de novo para ir), **✕ cues**, os atalhos de seção **⤳ Refrão** etc. e o **Loop A-B** livre.

### Mapa & Grade
O painel **MAPA DO VS** (detalhes abaixo): resumo, **Ajustar grade** com a onda em 3 bandas, **Cravar Tempo 1 agora**, **◀ 1 tempo / 1 tempo ▶**, **Ajuste fino** em ms, **Andamento Fixo | Mapa Variável**, compasso e **Detalhes técnicos / Candidatos de BPM**.

**Seções (v7.8.5-2)**, no fim do **Ajustar grade**:
- **+ Seção no c. N** marca o compasso da agulha (ou o primeiro à vista). Toque na seção para dar nome (Intro, Verso, Pré, Refrão, Ponte, Solo, Final ou outro), andar **◀ 1 comp. / 1 comp. ▶** ou **Excluir**. **Desfazer** volta a última mudança.
- A bandeira verde na onda mostra onde cada seção começa. As mesmas seções aparecem no Cockpit em pé, no card do Setlist e nos saltos de Loops.
- A seção fica presa ao **áudio**: se você girar ou deslizar a grade, ela acompanha a música e vai para o Tempo 1 mais próximo.
- Ficam num arquivo próprio, fora do mapa, e entram no **Backup .ZIP**. Backups antigos continuam restaurando normalmente.

### VS & Spotify
- **Biblioteca de VS:** o VS vinculado à música vem primeiro e títulos parecidos ganham o selo **Sugestão %**. Toque para tocar no Palco (VS de palco temporário — não altera o Setlist). **Nome** renomeia; **✕** exclui. Vincular: Setlist → Editar → Vincular VS.
- **+ Importar:** importa MP3 ou WAV. A análise do mapa começa na hora.
- **`L+R • 1.0x ▾`:** saída do VS (`L`, `R`, `L+R`, `Mudo`) e velocidade de estudo (`0.85x`, `0.90x`, `0.95x`, `1.0x`; o click acompanha).
- **Tocar no card de um VS** escolhe esse VS e abre o **Cockpit**. Se outro VS estiver tocando, o app pede confirmação antes de trocar. O **lápis** edita/renomeia e a **lixeira** exclui (sempre com confirmação e avisando as músicas do Setlist vinculadas).
- A referência do Spotify saiu daqui e fica na aba **Setlist** (V7.7).

### Mapa do VS (Linha do Tempo) e ajuste fino de sincronia
Na sub-aba **Mapa & Grade**, o painel **MAPA DO VS** revisa a detecção:
- Resumo: `BPM • compasso • Tempo 1 em mm:ss.ms` e as notas de **Aderência**, **Estabilidade** e **Confiança**.
- **Candidatos de BPM (toque para usar):** troque para a metade/dobro se a análise errou o pulso.
- **Tempo 1 (downbeat):** marca onde cai o "1" sem mudar o BPM. Use **◀ 1 tempo** / **1 tempo ▶** para pular uma batida.
- **Ajuste fino (ms):** `−20 ms`, `−5 ms`, `+5 ms`, `+20 ms` para colar o click no ataque do VS.
- **Ouvir do Tempo 1:** toca a partir do ponto marcado para conferir.
- **Salvar Tempo 1** grava no `.beatmap`; **Descartar** desfaz; **Voltar ao automático** apaga a revisão manual.
- Avisos como "BPM muda de X (1ª metade) para Y (2ª metade)" indicam mapa variável: confira as transições.

---

## 5. Aba Mixer

### Saída do App (Cabo Y / Fone)
- **Master Saída:** volume geral.
- **Backing Track (VS)** com **Canal VS:** `L`, `R`, `L+R`, `Mudo`.
- **Metrônomo (Click)** com **Canal Click:** `L`, `R`, `L+R`, `Mudo`.
- **Lista | Blocos (v7.8):** em **Blocos**, Master, VS e Click viram 3 faders grandes lado a lado. Arraste para cima ou para baixo, ou use **−/+** (5% por toque). A escolha fica salva. Os stems do Estúdio têm mixer próprio e não aparecem aqui.

### Entrada (Gravação & Afinador)
A cadeia de entrada é: Ganho → EQ de 3 bandas → HPF → Gate → Compressor → Limiter. O medidor **GR** mostra quanto o compressor está reduzindo. As abas **Presets**, **Ganho & EQ** e **Dinâmica n/4** trocam a seção (n = efeitos ligados).

### Presets
| Preset | Ganho | Grave / Médio / Agudo | HPF | Gate | Comp. | Limiter | Uso |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Direto (Interface USB)** | 0 dB | 0 / 0 / 0 dB | — | — | — | ✓ | Sinal limpo de interface ou mesa |
| **Show In-Ear** | 0 dB | −1,5 / +1,5 / +1,0 dB | ✓ | ✓ | ✓ | ✓ | Mix do in-ear ao vivo |
| **Mic do Aparelho** | +3 dB | −3,0 / +1,0 / +2,0 dB | ✓ | ✓ | ✓ | ✓ | Microfone interno do celular |
| **Bateria Kit** | −2 dB | +2,5 / −2,0 / +3,0 dB | ✓ | ✓ | ✓ | ✓ | Kit de bateria acústica |

**↺ Desfazer (v7.8):** depois de trocar o preset ou de **Zerar EQ**, um toque devolve ganho, EQ e dinâmica exatamente como estavam.

### Ganho & EQ
- **Ganho (Trim):** −18 a +18 dB. Ajuste até o medidor ficar no verde/âmbar nos trechos mais fortes.
- **Grave (100 Hz)**, **Médio (1 kHz)**, **Agudo (8 kHz):** ±12 dB cada. **Zerar EQ** volta tudo a 0.

### Dinâmica & Proteção da Gravação
- **Corte de Grave (HPF 60 Hz):** remove ronco de palco e vibração de pedestal.
- **Noise Gate (-50 dB):** silencia chiado de fundo nas pausas.
- **Compressor (3.0:1):** equilibra picos de caixa e ataque.
- **Limiter de Proteção (-1.5 dB):** evita distorção digital (clipping) no WAV. Deixe sempre ligado.

---

## 6. Aba Setlist

### Criação manual
1. Toque em **+ Música**.
2. Preencha o nome. **BPM**, **Compasso** (ex.: `6/8`) e **Tom** (ex.: `G`, `Am`) são opcionais — vazio = não informado. O compasso aceita `N/4` ou `N/8` com N de 2 a 12.
3. Cole a **Letra / Cifra / Deixas** e, se quiser, o link do Spotify.
4. Toque em **Salvar**.

### Tela do Setlist (V7.7)
- **Cabeçalho numa linha:** `SETLIST • BANDA (N)` e, à direita, **↻** (sincronizar a playlist), **Online** e **+**.
- **Busca:** campo "Buscar nas N músicas..." logo abaixo.
- **Bloco do Spotify:** vem **aberto** com a prévia, os botões **Link** e **Abrir no Spotify** e o seletor do toque. Recolhe e abre pela seta **▴ / ▾** (não existe mais o botão Ocultar). Em pé, ele fica no topo e rola junto com as músicas, **sem parar o player** (v7.8d).
- **Cards de música:** título, `Artista • BPM` e, à direita, os atalhos **▶ VS** (se houver VS vinculado), **Spotify**, **Letra** e o **lápis**.
- **► Palco (v7.8):** o card da música escolhida mostra o botão **► Palco**; sem VS vinculado, `Sem VS · só Click`.
- **Tocar numa música** sempre a seleciona para o app inteiro (Palco, Letra, Mapa; o VS só pelo vínculo manual) e você continua no Setlist.

### Repertório e montagem (v7.8d)
- **Linha de totais:** quantas músicas, a duração somada dos VS vinculados e **X de Y prontas**. Pronta = tem um VS vinculado **por você**; o app só lê o vínculo, nunca cria. Música sem VS fica fora da soma. (Se o arquivo do VS sumiu do aparelho, quem avisa é o **✓ Show**.)
- **Nota curta:** no editor, até 60 letras (ex.: `capo 2, entra só voz`). Aparece no card.
- **Seção atual:** com o VS tocando, o card da música ativa mostra em que seção você está, quando houver mapa ou letra com `[Seção]`.
- **Mudar a ordem:** lápis → **Ordem, cor e contagem desta música** → **▲ / ▼**.
- **Desfazer:** depois de excluir ou mover, a barra **Desfazer** aparece no topo do Setlist, até você usar ou fechar.
- **Adicionar várias:** a janela **Online** continua aberta depois de cada **+** e marca **✓ Adicionada**; no editor de música nova há **Salvar e nova**. Adicionar não troca a música ativa.

### Setlist em PDF ou texto (v7.9)
No fim da lista (e em **✓ Show**), **Setlist em PDF** gera folhas A4 com letra grande: número, título, artista, BPM, compasso, tom, duração, `Pronta` ou `Sem VS` e a nota. **Setlist em texto** manda o mesmo conteúdo para WhatsApp, e-mail e afins. Vai sempre o Setlist inteiro, mesmo com a busca ativa, e o que você não preencheu não aparece.

### Spotify ao rolar a lista (v7.8d, em pé)
- Em **Prévia**, quando o card grande sai da tela, uma barrinha de uma linha fica presa abaixo da busca: a música da prévia, **↑ Player** (volta ao topo) e **Abrir** (app do Spotify, se houver link).
- **Ícone do Spotify no card:** põe a música na prévia e sobe a lista até o player. Ele **não** troca a música do Palco nem para o VS. Tocar no **nome** continua selecionando a música sem mexer na rolagem.
- A barrinha não tem ▶/⏸: o player é uma página do próprio Spotify e o app não consegue comandá-lo com segurança. Use **↑ Player**.

### O que o toque faz: `Só sel. | Prévia | App`
- **Só sel.** (padrão, bom para o show): só seleciona; nada toca nem abre.
- **Prévia:** seleciona e carrega no mini player do Spotify a **faixa** da música (link de faixa: `open.spotify.com/track/…` ou `spotify:track:…`). Sem link de faixa, só seleciona.
- **App:** seleciona e abre o app do Spotify **só se a música tiver link de faixa** (nunca a playlist inteira).
- O campo **Link** do bloco continua aceitando só **playlist ou álbum** do setlist.

### Importação limpa de repertório
- **Playlist:** importa as faixas de uma playlist/álbum do Spotify da banda. Entram só os nomes — **sem BPM, compasso ou tom inventados** (aparece `-- BPM`).
- **Online:** busca a música no catálogo online e adiciona com letra (**+ Letra**) ou letra sincronizada (**+ Karaokê**).
- **Filtrar músicas:** campo de busca do setlist.

### Vínculo manual com VS
1. Toque no botão de edição ao lado da música → **Editar Música & Vínculo VS**.
2. Em **VS Vinculado a esta Música (manual)**, escolha o VS da lista ou **+ Novo Áudio**. O vínculo vale ao **Salvar**.
3. Com `.beatmap` confiável, o editor mostra `.beatmap: BPM • compasso`. Sem mapa confiável, revise o mapa no Palco.
4. Também é possível vincular uma **Gravação Salva** para usar no Palco/Karaokê.

Prioridade do click ao abrir a música: valor manual da música → `.beatmap` confiável do VS vinculado → padrão da banda.

### Letras, cifras e deixas
O editor aceita texto livre com marcações como `[Intro]`, `[Refrão]` e acordes. **Buscar Letra Online (+ Karaokê)** importa letras com tempo para o modo Karaokê do Palco.

---

## 7. Aba Afinador

### Em pé e deitado (V7.7)
- **Em pé:** o mostrador em cima e os controles embaixo, cabendo inteiros no S25 sem rolar, com o **Ouvir Tom Alvo** à vista.
- **Deitado:** mostrador à esquerda com a leitura numa linha só (`nota | cents | Hz`) e só os números `-50 / -25 / 0 / +25 / +50` no arco; controles à direita.
- **Controles:** no topo, o seletor **Cromático / Cordas | Bateria (Hz)** (em tela apertada aparece `Crom./Cordas`); depois **Cromático | Drop D** lado a lado e as cordas em duas fileiras iguais (`6ª E2 · 5ª A2 · 4ª D3` / `3ª G3 · 2ª B3 · 1ª E4`). Na Bateria, as peças ficam em duas fileiras de três.

### Leitura do manômetro
- Mostrador de **−50 a +50 cents** (A4 = 440 Hz). Faixa verde = ±5 cents; âmbar = ±5 a 15; vermelho = acima de 15.
- Mostra a nota com a oitava (ex.: `A₄`), o desvio em **cents** e a frequência em **Hz**.
- Indicadores **♭** (nota baixa) e **♯** (nota alta) acendem fora da zona verde.
- **Detecção de estabilidade:** com |cents| ≤ 3 por 350 ms na mesma nota, o ponteiro trava no verde e aparece **✓ AFINADO**. A trava só sai acima de 5 cents. A última nota fica na tela por 650 ms quando o som some.
- Instruções abaixo do mostrador: "Nota baixa (♭): aperte a corda / suba a afinação", "Nota alta (♯): afrouxe a corda / desça a afinação", "Quase lá — segure a nota".

### Cromático / Cordas
Toque a corda solta e afine até travar no verde. Os chips de corda mostram as notas-alvo; toque num chip para escolher a referência.

### Bateria (Hz)
Afina peças da bateria pela **frequência fundamental**: escolha a peça (caixa, tons, surdo, bumbo), bata suavemente perto da borda e ajuste as tarraxas até a leitura em Hz bater com o alvo. Use **−1 / +1 Hz** para ajustar o alvo e anote os seus valores em Perfil → **Notas de Afinação** (ex.: `Caixa 196 Hz • Bumbo 60 Hz`).

### Tom de referência
**Ouvir Tom Alvo (Hz)** toca uma senoide de referência na saída para afinar de ouvido.

> O afinador usa a entrada de áudio: se aparecer "Ligue a entrada de áudio para afinar", toque em **Ligar Entrada**.

---

## 8. Aba Gravar

### Cabine (v7.8)
De cima para baixo, sem rolar a tela:
1. **Cabeçalho:** `● Pronto para gravar · XX,X GB livres · música ativa`. Gravando, o ponto fica vermelho e pisca. Com menos de 1 GB livre ele fica âmbar.
2. **Visor:** tempo `00:00:00` e **NÍVEL DE ENTRADA** em 32 LEDs com pico retido.
3. **FONTES:** **Entrada**, **VS** e **Click**, em qualquer combinação (pelo menos uma). VS e Click marcados começam a tocar junto com o REC. Se o **VS** estiver ligado sem nenhum VS carregado, aparece um aviso âmbar. O áudio da entrada é alinhado ao que soou no fone (compensação de latência ida-e-volta).
4. **GRAVAR (REC).**
5. **Formato.**

Com o celular deitado, FONTES e REC vêm antes do visor.

### Estéreo ou Mono
- **Estéreo:** mantém os lados separados (ex.: VS no L, Click no R, entrada nos dois). Ideal para mixar depois.
- **Mono:** arquivo menor, tudo somado num canal. Ideal para ideias rápidas.

### Áudio Puro ou Áudio Mixado (v7.1)
Vale para a entrada no WAV e no vídeo (também no popover Áudio/Sync do Vídeo):
- **Áudio Puro (padrão):** o sinal da interface entra no arquivo sem nenhum processamento (nem ganho, EQ, dinâmica ou limiter).
- **Áudio Mixado:** a cadeia do Mixer (ganho, EQ de 3 bandas, HPF/gate/compressor) + **Reverb/Sala** + **Limiter de segurança −1 dB**, **só no arquivo**. Os controles **Reverb** e **Sala** só aparecem neste modo. O que você ouve no fone/interface não muda.

Fontes e formato ficam travados durante a gravação. O modo entra no backup.

### Gravar e exportar WAV
1. Toque em **GRAVAR (REC)**.
2. Para encerrar, toque em **PARAR E SALVAR**. VS e Click param juntos.
3. O arquivo (WAV 48 kHz, 16 bits) aparece em **Gravações salvas**.

### Gravações salvas (v7.8)
- **Uma linha por gravação:** **▶** ouve; o nome abre a barra de posição, **|◄**, **−10s / +10s** e **+ Usar como VS**. Só a gravação ativa fica aberta.
- **⋮:** **Renomear e vincular**, **Compartilhar**, **Abrir no Palco** (se houver música vinculada) e **Excluir**, com confirmação e travado no **Modo show**.
- **Nome automático:** `Banda — Música (DD/MM HHhMM)`, com a banda e a música ativas na hora do REC; sem música ativa, `Gravação (DD/MM HHhMM)`. Isso não vincula a gravação à música.
- **Nome livre:** use acentos, espaços e traços. O arquivo no aparelho continua `StageRec_AAAAMMDD_HHMMSS.wav`, então nenhum vínculo quebra. Ao compartilhar, vai o nome bonito, sem os caracteres que Windows e nuvens recusam.
- **Gravações antigas** aparecem pela data (`18/12/2026 · 22:06`), sem renomear nada.
- **Vínculo com a música:** só o que você escolher em **Renomear e vincular**.

> Se o armazenamento encher, a gravação é encerrada com aviso e o WAV gravado até ali é preservado.

### Proteções da gravação (v7.1.9)
- **Cabo USB puxado gravando:** se a interface USB cair durante uma gravação que usa a entrada, a gravação **para e é salva** até o ponto da queda, com aviso vermelho. Religue a interface e grave de novo. Na aba **Vídeo**, a gravação de vídeo continua (com o microfone que sobrar) e aparece só o aviso vermelho.
- **Gravações longas:** ao chegar perto de 2 GB (cerca de 3 h em estéreo 48 kHz), o WAV é dividido sozinho em `StageRec_…_parte2.wav`, `_parte3`… (na lista, **· parte 2**) sem cortar a gravação nem perder áudio. O aviso final diz em quantas partes ficou.
- **Queda do app ou do aparelho gravando:** o WAV interrompido é **reparado automaticamente** na próxima abertura (aviso "gravação(ões) interrompida(s) … reparadas e salvas").
- Se o cabeçalho do WAV não puder ser fechado na hora (disco cheio, cartão removido), o app avisa e o reparo acontece na próxima abertura.

---

## 9. Aba Vídeo

### Visão geral
Grava ensaios e shows em vídeo com o áudio direto da mesa/interface, já sincronizado com VS e Click.

### Visor limpo (layout v6.0)
O visor fica 100% livre, em pé e deitado. Só três faixas de controle aparecem:
1. **Topo:** formato, cronômetro, temperatura, **Travar Tela**, **Limpar HUD** e o **VU** fino.
2. **Gaveta de Palco:** uma linha discreta de 3 ícones logo abaixo do VU.
3. **Base:** só a pílula de **zoom** e a linha **Galeria • REC • Trocar Câmera**.

### Topo e monitoramento
- **1080p • 60p**, cronômetro, **temperatura** do aparelho, **Travar Tela** e **Limpar HUD**.
- Barra fina de **VU** com aviso de clip e de pouco espaço.
- Quando o aparelho esquenta demais, aparece o aviso "Temperatura alta" sugerindo ativar a **Tela Palco** ou usar 30 fps.

### Gaveta de Palco (ícones compactos)
Três botões-ícone pequenos, lado a lado. O ponto luminoso no canto acende quando o recurso está ativo:

| Ícone | O que mostra | Ponto aceso quando |
|---|---|---|
| **Áudio/Sync** (3 pontos + onda) | Pontos coloridos: verde = IN, ciano = VS, âmbar = CLK (apagado = fora do vídeo) | VS/Click disparam junto do REC (`▶ SYNC`) |
| **Palco & Visual** (ícone de palco) | Abre os controles visuais da câmera | Há guia, horizonte, lanterna, trava de luz ou borda REC diferente do padrão |
| **Timers** (cronômetro) | Mostra o resumo (ex.: `5s/30m`) quando ligado | Contagem de início ou Auto-Stop ligados |

- Cada ícone abre um **popover** que desce logo abaixo da gaveta. Ele nunca cobre o zoom nem o REC (se o conteúdo for grande, rola dentro dele).
- **Para fechar:** toque de novo no mesmo ícone **ou** toque uma vez na imagem (fora do popover). Esse toque só fecha — não muda o foco.
- Durante a gravação aparece um 4º ícone, **Marcar Corte** (bandeira). **Timers** fica travado enquanto grava.

### Áudio/Sync (popover)
Mostra quais fontes entram no áudio do vídeo e se VS e Click disparam junto do REC, no primeiro quadro:
- **✓ Entrada / ✓ VS / ✓ Click** e **✓ Tocar VS/Click ao gravar**.
- **Ganho** do áudio do vídeo, **Estéreo/Mono**, **+WAV** (salva também um WAV separado) ou **Só MP4**.
- **Latência USB:** mostra a ida-e-volta medida e permite o ajuste fino manual.

### Vídeo (formato)
Toque no selo de formato do topo (ex.: **1080p•60p**):
- **Modo Reels:** 1080p • 60 fps • guia 9:16.
- **Modo Show (2h):** 1080p • 30 fps • HEVC • **Blocos 15m** (arquivos de 15 minutos para shows longos).
- Codec **H.264** ou **HEVC**.

### Palco & Visual (popover)
**Borda REC / Cantos REC / Sem Borda** (aviso visual de gravação), **Guias** (grade 3x3, guia 9:16), **Horizonte**, **Travar Luz/Foco**, **Lanterna**, **Nome Música** na tela e **Tela Palco** (escurece a tela para economizar bateria e temperatura sem parar a gravação).

### Timers (popover)
**Início (Flash):** contagem regressiva antes do REC. **Auto-Stop (Flash):** para sozinho após o tempo escolhido (**Livre** = sem limite).

### Zoom, foco e exposição
- Pílula compacta de zoom (`0.6x`, `1.0x`, `2x`, `3x`, `5x`, `10x`, conforme as lentes do aparelho), sozinha logo acima do REC — deitado, ela flutua sobre a base da imagem. Gesto de pinça também funciona.
- **Foco por toque:** toque na imagem; o retículo encaixa e some. **Brilho EV** com **Reset**.
- **Alternar Frontal/Traseira** pelo botão da direita.

### Gravação, rotação e trava
- **REC** grande no centro; **Galeria** à esquerda (**Vídeos Gravados**, renomear, tela cheia, excluir).
- **Rotação contínua:** girar o celular durante a gravação só reorganiza os controles — a gravação não é interrompida.
- **Travar Tela:** bloqueia toques acidentais durante a gravação (toque para cancelar).
- **Marcar Corte** (ícone de bandeira na Gaveta de Palco, só durante a gravação): registra o instante para edição (salvo num `.txt` ao lado do vídeo).
- Os vídeos ficam em **Movies/StageReaper**.

> Não é possível gravar vídeo e áudio-só ao mesmo tempo: pare a gravação da aba Gravar antes do REC de vídeo (e vice-versa).

---

## 10. Aba Estúdio (partitura, TAB, cifra e transcrição offline)

O Estúdio é a 7ª aba. Tudo roda no aparelho, sem internet (a internet só é usada para baixar pacotes de modelos e SoundFonts uma vez). Cada música do Setlist tem no máximo uma partitura no Estúdio; o VS, o `.beatmap` e o Setlist nunca são alterados por ele.

### Abrir uma partitura
No menu **Estúdio** da tela:
- **Importar arquivo (.gp, .mid, MusicXML, cifra):** Guitar Pro (`.gp`, `.gp3`, `.gp4`, `.gp5`, `.gpx`), MIDI, MusicXML ou cifra em texto (`.cho`, `.crd`, `.txt`…).
- **Buscar na web (música + banda):** abre a busca e importa o arquivo baixado.
- **Transcrever áudio (VS, stems ou IA offline):** gera partitura, TAB e cifra a partir do VS vinculado (veja abaixo).
- **Exportar Guitar Pro (.gp)** e **Exportar MIDI (.mid):** salvam a partitura atual (com as suas edições).
- **Remover partitura:** apaga só o projeto do Estúdio desta música.
- **Restaurar original da IA:** desfaz as suas edições e volta à partitura que a transcrição entregou (aparece só em partituras transcritas e pede confirmação). O original guardado nunca é alterado.

A partitura é desenhada pelo **alphaTab** (MPL-2.0). Os botões **Ritmo, Braço, Acorde, Letra e Bateria** trocam a vista; toque numa faixa para exibi-la (Solo tem prioridade sobre Mute).

### Tocar junto com o VS (Sincronia)
- **VS**, **Synth** e **Misto** escolhem o que soa: só o VS, só a partitura no sintetizador, ou os dois juntos.
- O cursor segue a grade do **`.beatmap`** do VS. Sem VS vinculado o cursor fica parado; sem `.beatmap` confiável ele segue o andamento do arquivo.
- **Ajustes de sincronia** (recolhíveis): deslocamento da música e da tela em ms e compasso inicial.
- **Loop A–B:** toque em A, depois em B, para repetir um trecho.

### Ferramentas de estudo (v7.2)
Ficam na barra de prática do Estúdio (o Palco não muda):
- **Count-in 1 comp.:** com a chave ligada, o Play conta um compasso de clique (a 1ª batida acentuada) e só então o VS anda, a partir de onde o cursor está. O andamento da contagem é o do `.beatmap` naquele ponto, já na velocidade de estudo. Tocar Play de novo durante a contagem cancela.
- **Speed Trainer** (submenu com seta): escolha **Início** e **Teto** (ex.: 70% → 100%), ligue e marque o **Loop A–B**. A cada volta completa a velocidade sobe **+5%** até o teto, sem mudar o tom.
- **Tom (semitons):** transpõe de **−6 a +6** o VS (ou os stems) pelo mesmo Signalsmith Stretch da velocidade, e o sintetizador acompanha. No Palco o tom nunca muda.
- **✎ Editor rápido TAB:** com a chave ligada, toque numa nota da tablatura: para cada nota da batida aparecem **Corda aguda ↑ / Corda grave ↓** (mesma nota em outra corda, casa recalculada) e **Casa −1 / +1** (meio tom). Grava na partitura, com Desfazer no modo edição.
- **A/B stem × synth:** com os stems gerados, compara em um toque o **stem da pista exibida** (A — por exemplo, a guitarra separada) com a **pista da TAB no sintetizador** (B). Também fica no Mixer de stems. **A/B desl.** volta ao normal.

### Mixer de stems (v7.2)
- Menu do Estúdio → **Mixer de stems**. Na primeira vez, toque em **Gerar stems** (usa o separador neural instalado: 4 stems no Pacote Rápido, 6 no Estúdio HD). Leva alguns minutos; mantenha o Estúdio aberto.
- Cada stem tem **Volume (0–150%)**, **M** (mudo) e **S** (solo). Eles tocam no mesmo tempo do VS, com loop e velocidade de estudo.
- Com tudo a **100%** o som é exatamente o VS original. Ao mexer, um limitador de segurança segura os picos em −1 dBFS.
- A chave no topo alterna entre **stems** e **VS original** na hora. A mistura fica salva por música; **Zerar (100%)** volta ao original.
- Os stems ocupam espaço (cerca de 4–6× o VS). Apague os de uma música no próprio mixer ou todos em Perfil → **Limpar cache de stems**. O Palco nunca toca stems.

### Edição, letra e cifra
- **Editar partitura:** toque numa nota e use as setas de batida, Ponto, Tercina, Pausa, Apagar, Desfazer/Refazer; **Concluir edição** grava.
- **Copiar, Colar e Desfazer (v7.8):** com a música parada (ou editando), toque numa batida e a barra aparece na tela. **Copiar compasso N** leva o compasso inteiro; **Copiar nota** leva só as notas daquela batida (corda e casa, ou peças da bateria), sem técnicas como bend e slide. Toque no destino e em **Colar** (dá para colar várias vezes). A nota colada mantém o ritmo da batida de destino. O app recusa, dizendo o motivo, se a afinação ou o tipo de pista forem diferentes; no compasso, também se a fórmula for outra ou se ele não fecha. No **Modo show** a barra só aparece editando.
- **Letra:** distribui sílabas (`can- tar`) a partir da nota tocada, ou usa a letra do Setlist.
- **Cifra:** a transcrição gera uma cifra sincronizada (troca de acordes por meio-compasso, com o baixo). As linhas quebram na largura da tela, com cada acorde preso à sua sílaba, e a linha atual mostra o compasso que está tocando.
- **Barra da cifra (v7.8):** `Original`, `Tom cifra`, `Capo` e **Aa**. O **Aa** abre **Tamanho da fonte**, **Seguir a música**, **Tom cifra** e **Capo**. O **Tom cifra** muda só os acordes escritos; para mudar o som, use **♯ Tom** no player. **Capo** mostra as formas para tocar com o capotraste naquela casa. Tom e capo são salvos na música e entram no **Backup .ZIP**.
- **Apagar cifra:** menu **⋮**, com confirmação e travado no **Modo show**.

### Leitura da partitura (v7.8)
- **Pauta+TAB | Só TAB | Só Pauta:** acima da partitura (deitado, na linha do título).
- **↔ Linha / ▤ Página (em pé):** em **Linha** a partitura fica numa linha só que rola para o lado, sem espremer os números; **Página** é o modo antigo. A escolha fica salva. **A− / A+** muda o tamanho.
- **◫ (deitado):** esconde a coluna de controles para ler; o Play continua na linha do título.
- **`c. 49 · ♪ 50`:** o primeiro número é o compasso do VS, igual no Palco, no player e na Cifra. O `♪` é o número desenhado na pauta, que conta a anacruse como compasso 1. Só aparece quando os dois são diferentes.
- **Faixa âmbar "VS avulso…":** o VS carregado não é o da música aberta. O app só avisa; não troca o VS nem a partitura.

### Sintetizador e SoundFonts (.sf2)
- O sintetizador nativo usa **SONiVOX** embutido ou os pacotes baixáveis (ex.: **Estúdio Completo HD — FluidR3 GM**), sugeridos pelo perfil de hardware.
- **.sf2:** importa uma SoundFont sua. O arquivo é lido direto pelo motor C++ (sem passar pela memória Java), até 256 MB, e entra no **Backup .ZIP**. Se um dia ela não abrir, o Estúdio usa a SONiVOX só naquela sessão (**SONiVOX GM (temporária)**) e mantém a sua guardada.

### Perfis de hardware
No Perfil (cartão de desempenho, com **Automático (Recomendado)** para o aparelho) ou no chip **Perfil:** da tela de transcrição, que alterna entre os três:

| Perfil | Janelas | Threads | Motores principais |
|---|---|---|---|
| **Leve** | 8 s | 2 | Basic Pitch + PESTO + ADTOF (pico < 200 MB) |
| **Equilibrado** | 12 s | 4 | MuScriptor small + ADTOF |
| **Estúdio HD** | 26 s | até 6 (MuScriptor calibra 4/6/8) | HTDemucs 6 stems + MuScriptor medium + ADTOF; libera o MuScriptor large |

### Transcrição: fontes e modelos
**Fonte do áudio:** VS (Mid/Side, rápido), stems importados, **IA Rápido (4 stems)** ou **IA Estúdio HD (6 stems, HTDemucs)**. Os stems da IA ficam guardados e são reaproveitados se o VS e o pacote não mudarem.

| Modelo | Onde entra | Observação |
|---|---|---|
| **MuScriptor small / medium / large** | guitarra, baixo, voz (e teclado opcional) | transformer que escreve notas direto; **medium = padrão recomendado do Estúdio HD** |
| **ADTOF** | bateria | bumbo, caixa, tons, chimbal e pratos, com velocity pelo pico de cada golpe |
| **PESTO** | voz | principal (Voz = PESTO) ou reserva **depois** do MuScriptor, só se ele devolver 0 notas de voz |
| **Basic Pitch** | teclado, cifra (opção) e reserva | embutido no app; só roda na pista em que está marcado ou como reserva declarada |
| **Transkun V2** | piano (pista de Teclado) | opcional, pacote próprio |
| **Beat This!** | grade | confere o `.beatmap`; o relatório diz qual grade foi usada |

**Motor por pista (v7.1):** só roda o motor marcado com ✓ em cada pista ligada — nada roda escondido. A reserva (fallback) existe só onde faz sentido (Voz MuScriptor → PESTO → Basic Pitch; Teclado MuScriptor/Transkun → Basic Pitch; Bateria ADTOF → energia; MuScriptor que não coube → Basic Pitch) e só entra **depois** que o motor escolhido devolve 0 notas ou falha. Toda reserva usada aparece em âmbar no topo do relatório, e o bloco **Motores executados** lista exatamente o que rodou.

**Cifra:** agora é uma linha do "Motor por pista": **Notas transcritas** (padrão — acordes tirados das notas de guitarra, baixo e teclado já transcritas, sem modelo extra; na bancada do Creatures of the Night acertou a raiz em 98% das batidas × 93–95% do Basic Pitch) ou **Basic Pitch** (piano-roll dos stems, opção manual).

**Cartões dos pacotes:** mostram só a instalação (**Instalado** + **Apagar**, ou **Baixar**). O ✓ aparece apenas na escolha do motor, no "Motor por pista".

**Recalibrar BPM / Tempo 1 com stems:** em **Grade rítmica**, quando os stems da IA desta música já estão guardados, **Recalibrar com stems** roda o analisador do Palco no stem de bateria (+ baixo), sem separar de novo, e mostra **Atual × Stems** (BPM, compasso, Tempo 1). Nada muda até você tocar **Aplicar ao .beatmap** — aí vira uma edição manual do mapa, conferida pelo motor (mapa de outra faixa é recusado).

**Re-scan de solo:** com a fonte **IA Estúdio HD** e Guitarra = MuScriptor, digite os compassos de solo da partitura (ex.: `34-36, 51`). O MuScriptor relê só esses compassos sobre Guitarra + Outros e troca só as notas deles; fora dos compassos marcados a guitarra não muda.

**Seletor do MuScriptor:** cada variante tem um cartão com nome, tamanho e estado (**Em uso**, **Baixada**, **Não baixada**) e os botões Usar / Apagar / Baixar.

> **MuScriptor large (Ultra / Experimental):** só para uso offline, sem pressa. No teste de referência (Creatures of the Night) levou 3,7× o tempo do medium e acertou **menos** notas de guitarra (80% × 91%) e baixo (84% × 94%); o ganho foi na voz e em menos re-ataques na guitarra. Exige 12 GB+ de RAM.

### Partitura transcrita: instrumentos, grade e teclado (v7.4 — rodada v7.6.8)
Validado no Galaxy S25 em *Abandoned* e *When The Lights Are Down*.
- **Instrumento certo pelo stem:** com a fonte **IA Estúdio HD**, cada nota que o MuScriptor escreve (menos a bateria) é conferida nos stems separados (baixo, guitarra, voz, piano e outros). O app mede a nota e o 2º harmônico dela em cada stem. Se um stem soa pelo menos **1,3×** mais forte que o segundo colocado, a nota vai para a pista dele (desde que caiba na extensão do instrumento e a pista esteja ligada); senão fica onde o modelo pôs. Na prática, baixo e voz deixam de aparecer no Teclado. O relatório mostra quantas notas trocaram de pista (por exemplo, "Teclado→Baixo" com a contagem).
- **Cache preso ao VS:** o áudio de centro/lados que a grade lê é guardado com a impressão digital do VS (`gridmid_<carimbo>.f32` e `gridside_<carimbo>.f32`). Trocou o VS, ele é refeito; uma música nunca usa o áudio de outra.
- **Grade do Palco na partitura:** quando o Palco já tem a grade unificada deste VS, a partitura usa exatamente essa grade, sem mover o **Tempo 1**. Quando o Estúdio usa a própria grade, a introdução sem bateria ganha a régua do groove (o andamento da banda), em vez do rubato batida a batida.
- **Andamento sem saltos:** a partitura só escreve mudança de andamento se ela for de 3% ou mais e durar pelo menos 2 compassos. Valores fora de metade/dobro do BPM da grade (o antigo "♩ = 400") e a introdução sem bateria ficam no BPM da grade. A sincronia com o VS continua compasso a compasso.
- **Teclado em pauta dupla:** piano e teclados (programas 0 a 7, também em MIDI importado) saem em **clave de sol + clave de fá**, divididos no **Dó central (C4)** quando há notas nas duas mãos.
- **Teclado limpo:** notas atacadas a até 35 ms umas das outras viram um acorde só (sem "apojaturas" falsas); notas muito curtas (menos de 60 ms) e fracas, típicas do pedal, saem.
- **Diagnóstico no relatório:** a linha "MuScriptor diag" traz a assinatura CRC32 do primeiro trecho com som e os 32 primeiros tokens. Serve para comparar o resultado do celular com o do computador se algo soar errado; não é preciso fazer nada com ela.

### Bateria: pratos calibrados (v7.5)
Na transcrição com **ADTOF**, os pratos passam por 4 etapas antes de entrar na partitura (o Palco não muda):
1. Um prato novo só conta 130 ms depois do anterior, a menos que seja um re-ataque real (crash duplo rápido continua).
2. O golpe precisa ter ataque agudo (5–16 kHz) no áudio da bateria; a cauda contínua do prato (*wash*) não vira nota.
3. Junto de um bumbo ou caixa (±35 ms) o limiar fica aberto (o crash da cabeça do compasso nunca se perde); longe deles ele exige um golpe mais firme.
4. Ataques fortes viram **Crash** (49, e 57 no segundo crash colado); condução regular vira **Ride** (51). A velocity vai de 55 a 127 pela força do golpe.

A chave fica no painel **Calibrar transcrição** (cartão **Calibração de pratos (ADTOF 4 etapas)**, logo acima de **Bateria: disparo duplo de pratos**) e também como **Filtro Pratos: ON / OFF** no cartão do pacote ADTOF, em Estúdio → Transcrever. Ela vem ligada e fica salva no aparelho. Como atua na detecção da bateria, vale na próxima transcrição (a regeneração pelo cache não refaz o ADTOF). Desligada, os pratos voltam ao pico do modelo e o relatório diz "Pratos (ADTOF padrão)". Ligada, o relatório mostra a linha "Pratos (ADTOF calibrado): X crash · Y ride; N de M picos descartados como cauda". A 1ª linha do relatório também traz o aparelho, a interface e a mesa cadastrados.

### Memória, quedas e avisos do relatório
- O cache do MuScriptor vive em memória nativa (fora do limite da memória Java) e é liberado a cada bloco de 5 s, ao terminar e ao **Cancelar**.
- Cada variante só abre com RAM livre suficiente (pesos + cache + 1,2 GB de folga); senão a transcrição desce: escolhida → medium → small → Basic Pitch.
- O relatório abre com um aviso **âmbar** quando desceu de variante e **vermelho** quando caiu no Basic Pitch (bem menos preciso).

### Governador térmico do MuScriptor
Antes de cada bloco o app lê a temperatura da bateria e se o app está em primeiro plano:

| Bateria | Threads do decodificador |
|---|---|
| abaixo de 43,5 °C | a melhor contagem calibrada (até 8) com espera ativa |
| 43,5 a 45,9 °C | 6, sem espera ativa |
| 46 °C ou mais, ou app em segundo plano | 4, sem espera ativa |

Ele volta a subir sozinho: de 4 para 6 abaixo de 45,5 °C (em primeiro plano) e para a melhor contagem abaixo de 42,5 °C. No fim, o relatório mostra quantos blocos rodaram em cada faixa e a temperatura máxima. Para a transcrição mais rápida, deixe o app aberto e o aparelho fora da capa/carregador.

### Cancelar e continuar usando
A transcrição roda num serviço com notificação: dá para sair da tela ou trocar de aba. Só **Cancelar** (na tela ou na notificação) interrompe; a memória é devolvida na hora. O **Monitor de Hardware (HUD)**, ligado no Perfil, mostra RAM, CPU e temperatura durante o trabalho.

---

### Layout em qualquer tela (v7.2)
O app escolhe o arranjo pela **classe da janela**, não só por estar deitado: celular em pé (barra de abas embaixo), celular deitado (barra lateral, cabeçalho compacto), dobrável e tablet (painéis lado a lado, cabeçalho completo). O Estúdio ganha painel lateral também num tablet grande em pé, e a barra de baixo do celular em pé rola sozinha para a partitura nunca sumir. As ações principais (**REC, Tocar/Pausar, Transcrever, Aplicar ao .beatmap, Atualizar**) têm no mínimo 56 dp e ignoram toque duplo; exclusões têm contorno vermelho e pedem confirmação; submenus mostram o valor atual e uma seta que gira ao abrir. Se o Android estiver com **Remover animações** ligado, o app também não anima.

## 11. Personalização Visual (Skins) e Backup

### Skins
Toque no ícone de paleta do cabeçalho:
- **Studio Padrão:** escuro moderno, ciano + verde.
- **Heavy Metal:** obsidiana, carmesim e bordas de aço.
- **Hard Rock Vintage:** carvão quente com dourado e âmbar.

Estilo de canto: **Arredondado Moderno** ou **Console Angular**. A escolha fica salva e vale para todas as abas (e para este manual). Só cores e cantos mudam — nenhum botão muda de lugar.

### Backup e restauração
Em Perfil → **Backup Completo**:
- **Exportar .ZIP:** configurações, bandas, setlists, VS, mapas `.beatmap`, ajustes do mixer, gravações WAV, vídeos, projetos do Estúdio (partituras, cifras, grade da transcrição) e a SoundFont `.sf2` importada.
- **Restaurar .ZIP:** recupera tudo num aparelho novo. O arquivo é conferido inteiro (estrutura, espaço livre e integridade de cada item) **antes** de trocar qualquer coisa: um .ZIP incompleto ou corrompido é recusado e a biblioteca atual fica exatamente como estava.
- **Exportar / Restaurar .JSON:** só as configurações (bandas, setlist, perfil), sem áudios.
- Pacotes de modelos de IA e SoundFonts baixáveis **não** entram no backup (são baixados de novo no Estúdio).

> Faça um backup .ZIP antes de cada turnê e guarde fora do celular.

### Atualizações
O card **Versão Instalada** (Perfil) mostra a versão do app (ex.: **v7.1**). **Verificar** consulta todas as Releases do GitHub (`leandrodsr/StageReaper-Mobile`):
- As tags são lidas sem diferenciar maiúsculas/minúsculas e comparadas pelos números: `V6.0`, `v6.0.0` e `V6.0.Final` valem **6.0**; `V5.0.video.on` vale **5.0**.
- **Release mais nova com APK:** o app baixa o `app-debug.apk` com barra de progresso, confere o arquivo (SHA-256 publicado no Release, mesmo app, versão mais nova e **mesma assinatura** do app instalado), para o VS/Click e fecha o motor de áudio, e instala pelo instalador do Android (na primeira vez, permita "instalar apps desconhecidos" para o StageReaper). Durante uma gravação ou transcrição a atualização espera.
- **Se o app fechar sozinho (v7.1.9):** o erro fica gravado no próprio aparelho (sem internet). Na abertura seguinte o app abre em modo seguro (sem abertura animada e sem o monitor de hardware nesta sessão) e mostra o aviso **"O app fechou inesperadamente"**, com **Compartilhar registro** para enviar o log a quem for ajudar.
- **Cancelar a atualização:** o motor de áudio volta exatamente como estava (entrada e/ou saída); VS e Click não voltam a tocar sozinhos.
- **Assinatura fixa (v7.1):** a partir da V7.1 todo APK sai assinado com a mesma chave, e as próximas versões atualizam por dentro do app. **Só desta vez**, quem está na V7.0 precisa instalar manualmente: (1) Perfil → **Exportar .ZIP** e copie o arquivo para fora do celular; (2) desinstale a V7.0 (trocar a chave exige isso, e o Android apaga os dados do app); (3) instale a V7.1; (4) **Restaurar .ZIP**. Se o app detectar um APK com outra assinatura, ele avisa e não tenta instalar.
- **Release mais nova sem APK anexado:** o botão abre a página da Release no navegador.
- **Repositório privado ou sem acesso à API:** o card mostra em âmbar *"Repositório privado ou sem acesso direto à API — toque para abrir Releases no navegador"* e o botão **Abrir Releases no navegador**. O app nunca diz "última versão" sem ter conseguido ler as Releases.
- **Token opcional (repositório privado):** em **Configurar Token do GitHub**, cole um token pessoal só de leitura (permissão *Contents: Read-only* neste repositório) e toque em **Salvar Token**. Com ele, a verificação e o download do APK funcionam direto no app. O token fica só neste aparelho e não entra nos backups; **Remover** apaga.

---

## 11.1 Tela de bloqueio e relógio (V7.7)
Com o app tocando, o card de mídia da tela de bloqueio (e do relógio conectado) mostra o **nome da música**, `170 BPM • Pronto` (ou `Tocando`, `Click`, `Contagem`) e a barra da música. Botões:
- **`|◄`:** volta ao início (mesma regra do botão do app; nada durante a contagem).
- **▶ / ❚❚:** toca ou pausa, com o fade escolhido em **Ajustes** (ver **Fade ao pausar**, na seção 4).
- **`►|`:** carrega a **próxima música** do setlist, **parada**, na ordem da banda. Com uma **busca ativa** na aba Setlist, segue a lista filtrada; apagou a busca ou saiu do Setlist, volta à ordem da banda. Na última música o botão some.
- **Click:** com o VS tocando, liga ou desliga **só o Click** e a música segue, mesmo com o **Link Click** (Sync Link) ligado. Com tudo parado, faz o mesmo que o botão do app: com o Link Click ligado, inicia o VS e o Click juntos.
- **Parar:** para o VS e o Click e volta o VS ao início.
- Durante uma gravação, esses botões não mexem no transporte (para parar a gravação, use **Parar e Salvar**).

## 11.2 Diagnóstico para o suporte (V7.7)
Se o Click engasgar ou a partitura demorar, os logs ajudam a achar a causa (precisa de um computador com `adb`):
- **Click:** com o Click tocando por ~1 minuto (de preferência no alto-falante e depois no fone Bluetooth), rode `adb logcat -s MetronomePerf`. Cada linha, a cada 2 s, mostra xruns, tamanho do buffer, rota de saída e o tempo do processamento de áudio.
- **Partitura:** entre no Estúdio duas vezes e rode `adb logcat -s AlphaTabPerf` (marcos `createWebView`, `alphaTabReady`, `soundFontLoaded`, `renderFinished` em ms).

## 12. Checklist Pré-Show

1. **Bateria** acima de 80% e carregador à mão; **Tela:ON** ligado.
2. **Modo avião** ou "Não perturbe" ativo (notificações não entram no PA).
3. Interface/cabos ligados **antes** de abrir o app; cabeçalho mostra **USB** e `IN:<interface>`.
4. **OUT:ON** e volumes: Master, Vol. VS e Vol. Click conferidos.
5. Rotas: **VS = L** (PA), **Click = R** (in-ear); na mesa, o click **não** vai para o Main.
6. Para cada música do setlist: VS vinculado, selo `Mapa: revisado` ou `Mapa: auto` sem ⚠, **Ouvir do Tempo 1** conferido.
7. Click em **1x (Semínima)**, Acento 1 ligado, Count-In conforme a banda combinou.
8. Mixer: preset certo e **Limiter de Proteção** ligado; medidor longe do vermelho.
9. Espaço livre no celular (mínimo 100 MB para vídeo; WAV estéreo usa ~11 MB por minuto).
10. Teste completo de uma música: Play → click no 1 → parar → sem estalos.

---

## 13. Solução de Problemas

### Latência (atraso no fone)
- Use fone com fio ou interface USB; **Bluetooth adiciona atraso** que nenhum ajuste corrige.
- Feche outros apps de áudio (Spotify, vídeos) antes do show.
- Na gravação com entrada, o app compensa a ida-e-volta medida. Se a sua batida ficar adiantada/atrasada no WAV, ajuste **Latência USB** na aba Vídeo → Áudio (positivo = a entrada chega mais tarde).

### Microfonia ou clipping
- **Clipping (vermelho / CLIP!):** baixe o **Ganho (Trim)** ou o ganho da interface; mantenha o **Limiter** ligado.
- **Microfonia:** desligue a monitoração direta, baixe o volume do retorno, ligue o **HPF 60 Hz** e o **Noise Gate**; afaste o microfone do celular/caixas.
- **Ronco/zumbido:** cabo sem aterramento ou fonte ruidosa — teste outro cabo/tomada.

### Sincronia do VS e do click
- **Click no dobro ou na metade:** no **MAPA DO VS**, toque no candidato certo (½x / 2x).
- **"1" no lugar errado:** use **◀ 1 tempo / 1 tempo ▶** e **Salvar Tempo 1**.
- **Click levemente adiantado/atrasado:** **Ajuste fino (ms)** de ±5 ou ±20 ms até colar no ataque.
- **Música com andamento variável (ao vivo):** confira se o mapa está variável; revise as transições indicadas no aviso.
- **`Mapa ⚠`:** confiança baixa — ajuste o BPM manualmente ou revise o mapa antes do show.
- **Metrônomo não inicia com o VS:** aguarde **Mapa: analisando** terminar ou desligue o **Link Click**.

### Permissões Android
- **Microfone:** necessário para IN, afinador e gravação. Se negado: Configurações → Apps → StageReaper → Permissões → Microfone → Permitir.
- **Câmera:** necessária para a aba Vídeo (**Autorizar Câmera**).
- **Notificações:** mantém os controles na tela bloqueada e o áudio rodando em segundo plano.
- **Instalar apps desconhecidos:** só para atualizar pelo próprio app.

### Interface USB não aparece
- Confira o cabo OTG/USB-C e a alimentação da interface.
- Toque em **USB/INTERNO** → reescanear, ou desligue e ligue **IN**.
- Ao desconectar o USB, VS e Click param por segurança: reconecte e dê Play de novo.

### O app fechou ou travou
- Reabra: bandas, setlist, mapas e gravações já salvas continuam no aparelho.
- Uma gravação WAV interrompida mantém o áudio gravado até ali.
- Mantenha o app atualizado (Perfil → **Verificar**). Se aparecer o aviso de repositório privado, use **Abrir Releases no navegador** ou configure o Token.
