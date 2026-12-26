# Porte do PokeIdle Hub para o Idle Lune — design

Data: 2026-12-26
Status: proposto (revisado apos builder check e respostas do usuario)
Autorizacao: o usuario informou que falou com o autor da extensao e ele liberou o porte.

## Intencao e por que

O Idle Lune hoje abre varias telas do PokeIdle em WebViews isoladas, com standby, vigia e
desempenho proprios. O PokeIdle Hub (extensao Chrome `knojfddobegkclaiiikgbihdbbagdaoc`,
v1.0.5, de joaovitorbogo) reune automacoes que o usuario considera essenciais para o jogo:
Auto Capture + Auto Hunt, Rotom Sniper (mercado), Potencial da evolucao final, `/rate` e o
resgate do Passe de Batalha. O objetivo e ter tudo isso dentro do Idle Lune, funcionando nas
telas do jogo e em uma tela de Cockpit, sem depender de navegador desktop.

O porte foi escolhido pelo usuario depois de eu apresentar tres caminhos (porte local com
runtime proprio, reimplementacao por modulos, runtime generico de extensoes). O usuario
respondeu "pode fazer o porte da extensao" apos confirmar a liberacao do autor.

Decisoes do usuario em 26/12/2026 (apos o builder check):
- **Voto automatico do IdleHub fica fora por enquanto** (nao portar `voto/jogo.js`,
  `voto/idlehub.js`, `background.js` de voto, WebView de voto, chaves `voto_*` nem aviso de
  atencao). O resgate do Passe (`voto/passe.js`) continua, pois e recurso do jogo.
- **Dados por tela**: dados da conta ficam isolados por tela; toggles, regras do Sniper e
  catalogos ficam globais. O Cockpit ganha seletor de tela.
- **Aviso de atencao do voto**: nao se aplica (voto fora do escopo).

## Objetivos

- Injetar os modulos da extensao nas telas do PokeIdle (origem `https://pokeidle.io`),
  mantendo o `standby.js` e o vigia do Idle Lune funcionando.
- Fornecer `chrome.storage.local` com `onChanged` reativo e visao global + por tela, e
  `chrome.runtime`/`chrome.tabs` suficientes para o codigo original.
- Abrir o Cockpit do Rotom Sniper em uma atividade propria em paisagem, com o mesmo
  armazenamento, seletor de tela e comunicacao com as telas.
- Expor os ajustes do popup original (Auto capturar, intervalo, Potencial, Resgate do Passe)
  em uma terceira aba "Hub" no drawer, nativa.
- Portar o resgate do Passe (opt-in) rodando dentro de cada tela do jogo, com status por tela.
- Manter o build privado do S20 FE (`br.com.artur.pokeafk`) funcionando com os 5 logins
  existentes; nao publicar nada no GitHub sem nova liberacao explicita (D-034).

## Nao-objetivos

- Voto automatico do IdleHub (`idlehub.io`, `voto/jogo.js`, `voto/idlehub.js`, chaves
  `voto_*`, `VOTO_*` no `background.js`, perfil/WebView de voto, notificacao de atencao).
  Fica para uma fase futura, se o usuario quiser; a bridge ja comporta um papel novo depois.
- Nao criar um runtime generico de extensoes Chrome/MV3 nem carregar CRX/zip de terceiros.
- Nao portar `background.js` como service worker; a logica dele vira Java (so o que resta:
  abrir Cockpit).
- Nao usar `popup.html`/`popup.js` como UI; o popup vira a aba "Hub" nativa.
- Nao portar `loja/` (material da Chrome Web Store) nem os icones da extensao.
- Nao alterar o agendamento do `alerta-email` no S20 FE.
- Nao publicar release, tag ou push sem autorizacao explicita.

## Anti-objetivos (o que faria o porte falhar)

- Quebrar o standby/pump, o vigia ou o mute geral do Idle Lune.
- Perder logins ou dados das 5 telas do S20 FE.
- Expor a bridge para paginas/iframes sem validacao (origens ou acoes arbitrarias).
- Misturar dados de contas diferentes (saldo, anuncios, logs, Passe).
- Depender de servidor/backend novo ou de codigo remoto.
- Copiar a extensao sem credito/registro da autorizacao.

## Restricoes

- Android stock, sem root; S20 FE `SM-G780G`, Android 13, WebView atualizado.
- `minSdk 28`, `targetSdk 33`, Java 17, `androidx.webkit:webkit:1.18.0`.
- WebView nao suporta extensoes Chrome; `addDocumentStartJavaScript` roda no mundo principal
  (mesmo mecanismo do `standby.js`).
- Cada tela tem perfil isolado de WebView (`MULTI_PROFILE`), entao `localStorage` e por tela;
  o armazenamento da extensao precisa ser central no app.
- O repositorio e MIT e publico; o codigo da extensao nao tem licenca explicita, mas o autor
  liberou o porte (registrar em `THIRD_PARTY_NOTICES.md` e `DECISIONS.md`).
- Nada de publicacao no GitHub sem "pode publicar".

## Abordagens consideradas

1. **Porte local com runtime proprio (escolhida)** — copiar os arquivos da extensao para
   `assets/hub/`, adaptar apenas o necessario (shim `chrome.*`, remover anti-inatividade que
   conflita com o standby, injecao via `addDocumentStartJavaScript`) e reimplementar em Java
   o que era `background.js`/popup. Reaproveita toda a logica testada da extensao; esforco
   medio; exige cuidado com conflitos de standby e com a UI desktop do Cockpit.
2. **Reimplementacao por modulos** — escrever Auto Capture/Hunt, Sniper, Potencial e `/rate`
   do zero. Fica 100% nosso, mas e muito mais demorado e arriscado (engine/ritmo/mercado sao
   grandes e mudam com o jogo).
3. **Runtime generico de extensoes** — o Idle Lune ganha um gerenciador de scripts e o
   usuario instala a PokeIdle Hub localmente. Nao distribui codigo de terceiros, mas nao
   entrega a extensao pronta e nao resolve o Cockpit/popup sozinho.

Escolha: **1**, usando a ideia de runtime proprio da opcao 3 como base (shim + bridge), com
a extensao embutida no app por autorizacao do autor.

## Como funciona hoje (relevante)

- `MainActivity` cria uma WebView por tela, com perfil `paneN`, e injeta `standby.js` em
  document-start para as origens permitidas (`Games.originRulesFor`). O standby controla
  rAF (15/30/60 fps), pump nativo (250–1000 ms), visibilidade/foco falsos, audio suspenso,
  pausa e mute; `__ilHealth()` devolve `frames,pending,standby,paused,muted`.
- O drawer tem duas abas (Telas, Saude) e toggles globais (AFK, mute, desempenho, alertas).
- A extensao tem: scripts MAIN em document-start (`hook.js`, `segundo-plano.js`,
  `captura-oculta.js`, `game.js`, `ritmo.js`, `engine.js`, `geo.js`, `ui.js`, `auto.js`);
  scripts de conteudo em document-idle (`auto-capture/content.js`, `potencial/content.js`,
  `rate/rate.js`, `rate/mercado.js`, `voto/jogo.js`, `voto/passe.js`, `voto/idlehub.js`);
  `content_script.js` que injeta `items_db.js` + `injected.js` e faz ponte
  `window.postMessage` ↔ `chrome.storage`; `background.js` (abrir Cockpit, keepalive, voto);
  `popup.html/js`; `cockpit.html/js` (UI desktop 1160x760).

## Decisoes de design

### 1. Runtime JS: `hub-shim.js` + bridge via `WebMessageListener`

- A bridge usa `WebViewCompat.addWebMessageListener(webView, "IdleLuneHub",
  allowedOriginRules, listener)` — o objeto so e injetado em frames cuja origem esteja nas
  regras permitidas (nada de `addJavascriptInterface` aberto a qualquer iframe). O listener
  Java recebe `sourceOrigin`, `isMainFrame` e `replyProxy`; **rejeita `!isMainFrame`**.
- Origens por papel: telas do jogo `https://pokeidle.io`; Cockpit
  `https://appassets.androidplatform.net`. Sem `idlehub.io`.
- Protocolo: JS chama `IdleLuneHub.postMessage(JSON.stringify({id, op, ...}))`; Java
  responde `replyProxy.postMessage(JSON.stringify({id, ok, result}))`. O shim guarda um mapa
  de promessas pendentes e resolve callback/Promise (as APIs `chrome.storage` sao async de
  qualquer forma).
- Ops: `storage.get/set/remove/clear`, `runtime.sendMessage`, `tabs.query`,
  `tabs.sendMessage`, `cockpit.saveTextFile`, `sniper.ruleBought` (incremento atomico de
  `totalBought` da regra), `cockpit.setPane` e `ping`.
- `hub-shim.js` (primeiro script do bundle) define `window.chrome.storage.local`
  (`get/set/remove/clear` com callback e Promise), `chrome.storage.onChanged`,
  `chrome.runtime.sendMessage/onMessage` (com `sender` e `sendResponse` sincrono),
  `chrome.tabs.query/sendMessage`, `chrome.runtime.id = 'idle-lune-hub'`, `lastError`
  indefinido e `window.__ilHub` (`dispatchStorage`, `dispatchRuntimeMessage`, `every`).
- `chrome.runtime.getURL` nao e exposto; os scripts que se auto-injetavam (`content_script.js`,
  `rate.js`, `mercado.js`) sao adaptados para nao precisar dele.
- Fallback (se `WebViewFeature.WEB_MESSAGE_LISTENER` nao existir no aparelho): shim sobre
  `addJavascriptInterface` exigindo um token aleatorio por carga, gerado em Java e passado
  apenas ao script injetado no frame principal; qualquer chamada sem token e recusada.
  Validar no S20 FE qual caminho esta ativo (`__ilHubBridge`).

### 2. Armazenamento central: `HubStore` com escopo global e por tela

- Arquivo JSON `hub_storage.json` em `filesDir`: `{"version":1,"global":{...},"panes":{"0":{...},...}}`.
  Cache em memoria, escrita atomica (tmp + rename) debounced (~250 ms) em thread propria;
  flush em `onStop`/`onDestroy`. Operacoes serializadas (synchronized) para evitar corrida
  entre mensagens das 5 telas.
- Chaves permitidas (whitelist): `enabled`, `intervalMs`, prefixos `rotom_`, `pip_`, `hub_`,
  `passe_`. Chave fora da lista e ignorada.
- **Chaves por tela** (isoladas em `panes["<indice>"]`):
  `rotom_player_gold`, `rotom_player_orbs`, `rotom_player_diamonds`, `rotom_player_vip`,
  `rotom_my_listings`, `rotom_sniper_logs`, `passe_ultimo`, `passe_proxima`, `passe_status`.
- **Chaves globais** (compartilhadas entre todas as telas e o Cockpit):
  `enabled`, `intervalMs`, `hub_potencial`, `hub_passe_auto`, `rotom_sniper_enabled`,
  `rotom_sniper_rules`, `rotom_sniper_config`, `rotom_market_catalog`, `rotom_rmt_catalog`,
  `rotom_items_names`, `rotom_items_dynamic`, `rotom_item_offers`, `rotom_pix_config`,
  `rotom_pending_cockpit_tab`, `pip_cache_v1`, `pip_x`.
- O shim da tela roteia transparentemente: script continua usando o mesmo nome de chave; o
  `HubStore` decide o bucket pelo papel e indice da WebView. `get(null)`/`get(objeto)` na
  tela devolve a visao mesclada (globais + chaves da propria tela); `remove`/`clear` na tela
  so apagam chaves da propria tela (globais sao alteradas pelo Cockpit/aba Hub).
- `set` compara JSON antigo/novo e devolve so o que mudou `{chave: {oldValue, newValue}}`;
  `remove` devolve `oldValue`. Mudancas de chave global sao despachadas para todas as telas e
  o Cockpit; mudancas de chave por tela vao para a tela dona e para o Cockpit (com o indice
  no envelope, para o Cockpit filtrar pela tela selecionada).
- `sniper.ruleBought`: o handler de `SNIPER_BOUGHT` no `hub-boot.js` deixou de fazer
  get→modify→set nas regras e chama a op atomica; o `HubStore` incrementa `totalBought` da
  regra e devolve as regras novas para broadcast. (Duas telas comprando ao mesmo tempo nao
  perdem incremento.)
- Settings do Auto Hunt/geo (`pokeidle-hunt:*`) continuam no `localStorage` isolado de cada
  WebView — ja sao naturalmente por tela e nao passam pelo `HubStore`.

### 3. Injecao nas telas do PokeIdle

- `installHubScripts(wv)` registra, uma vez por WebView, um bundle unico em
  `addDocumentStartJavaScript` para as origens `https://pokeidle.io` e
  `https://*.pokeidle.io`. O bundle e montado em Java concatenando os assets na ordem:
  `hub-shim.js`, CSS embutido em `<style>`, `auto-capture/hook.js`, `game.js`, `ritmo.js`,
  `engine.js`, `geo.js`, `ui.js`, `auto.js`, `items_db.js`, `injected.js`, `hub-boot.js`,
  e os scripts de DOM-idle embrulhados em DOM-ready (`auto-capture/content.js`,
  `potencial/content.js`, `rate/rate.js`, `rate/mercado.js`, `voto/passe.js`).
- Todo o bundle roda apenas no frame principal (`if (window.top === window) { ... }`).
- `hook.js`, `ui.js`, `auto.js`, `items_db.js` e `injected.js` entram sem alteracao de logica
  (so o bloco anti-inatividade do `injected.js` e ajustes de loop, abaixo).
- `standby.js` continua sendo registrado separadamente para todas as origens permitidas.
- `hub-boot.js` e o antigo `content_script.js` sem injecao de `<script>`: le
  `rotom_sniper_*` e posta `INIT_SNIPER`; escuta `storage.onChanged` e posta
  `SET_SNIPER_ENABLED`/`UPDATE_SNIPER_RULES`/`UPDATE_SNIPER_CONFIG`; escuta
  `runtime.onMessage` (acoes do Cockpit) e repassa para `window.postMessage`; escuta
  `ROTOM_SNIPER` e grava no storage (logs, saldo, VIP, anuncios, catalogos, itens,
  `SNIPER_BOUGHT` via `sniper.ruleBought`).
- `injected.js`: remover o bloco anti-inatividade (linhas 7–35: `document.hidden`,
  `visibilityState`, `hasFocus`, bloqueio de eventos, Web Lock, audio silencioso), que
  conflita com o `standby.js`. O resto (hook WebSocket, mercado, sniper, HUD) fica igual.
- `segundo-plano.js` e `captura-oculta.js` nao sao incluidos: o standby do Idle Lune ja
  mantem quadros/visibilidade/audio; a captura oculta depende de `document.hidden` verdadeiro,
  que o standby falsifica.
- Loops criticos passam a usar `__ilHubEvery(ms, fn)` (baseado em rAF, que o pump do standby
  alimenta): agendamento do `auto-capture/content.js`, varredura do `injected.js` (3 s),
  `avaliar` do `auto.js` (30 s) e `tick` do `voto/passe.js` (60 s). Assim eles continuam
  rodando em standby no passo do modo de desempenho.
- `potencial/content.js` ganha inicio/parada dinamicos por `hub_potencial` (sem precisar
  recarregar a tela): ao desligar, desconecta observer, remove selos/barra e para os loops;
  ao ligar, recarrega cache/X e volta.
- `rate/rate.js` e `rate/mercado.js`: remover o bloco de auto-injecao (`chrome.runtime.getURL`)
  e rodar direto no mundo principal, embrulhados em DOM-ready.

### 4. Cockpit: `CockpitActivity`

- Nova Activity registrada no manifest, `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`, imersiva,
  com barra nativa superior (Voltar + titulo) e WebView abaixo.
- WebView carrega `https://appassets.androidplatform.net/assets/hub/cockpit.html` via
  `WebViewAssetLoader` (sem `setAllowFileAccess`), com `hub-shim.js` incluido antes de
  `items_db.js`/`cockpit.js` no HTML copiado.
- `WebChromeClient` implementa `onJsAlert`, `onJsConfirm`, `onJsPrompt`, `onShowFileChooser`
  (importar JSON) e log de console; `WebViewClient` intercepta assets, abre links externos
  no navegador e mantem `appassets` dentro.
- Bridge do Cockpit: `tabs.query` devolve as telas PokeIdle registradas
  (`{id: indice, url, active, title: nome da tela}`), `tabs.sendMessage` entrega a mensagem
  ao `hub-boot.js` da tela alvo (via `evaluateJavascript`), `chrome.storage` acessa o mesmo
  `HubStore`.
- **Seletor de tela** no topo do Cockpit (Tela 1..5, usando os nomes do Idle Lune): o JS
  adicional `hub-cockpit.js` (pequeno, carregado depois do `cockpit.js`) cria o `<select>`,
  chama `__ilHub.setPane(i)` ao trocar e re-dispara a atualizacao dos dados da tela. No shim
  do Cockpit, `setPane(i)` faz `get`/`set` das chaves por tela irem para `panes[i]` e
  `onChanged` dessas chaves so ser entregue quando forem da tela selecionada. Chaves globais
  (regras, toggles, catalogos) continuam compartilhadas e valem para todas as telas.
- Exportar configuracao: `cockpit.js` chama `IdleLuneHub...` (via shim, op
  `cockpit.saveTextFile`) quando existe; fallback blob para navegador. Java salva em Downloads
  publicos via MediaStore no API 29+ (no API 28, pasta externa do app) e mostra Toast com o
  caminho.
- Layout: viewport largo + zoom por gesto; ajuste fino de escala apos teste no S20 FE.

### 5. Aba "Hub" no drawer

- Terceira aba (Telas | Saude | Hub), nativa, sem `popup.html`.
- Conteudo: credito ao autor; toggle Auto capturar (`enabled`, padrao false); intervalo em ms
  (`intervalMs`, padrao 800, passo 50, minimo 150, maximo 5000); toggle Potencial
  (`hub_potencial`, padrao true); toggle Resgate do Passe (`hub_passe_auto`, padrao false)
  com lista compacta do status por tela (`passe_ultimo`/`passe_proxima` de cada tela; ao
  ligar, zera `passe_proxima` de todas as telas); botao "Abrir Cockpit do Rotom Sniper"; dica
  de que Auto Hunt e o painel "Onde cacar?" ficam dentro do jogo.
- Sem controle de Voto automatico (fora do escopo).
- Toda alteracao grava no `HubStore` e dispara `storage.onChanged` para as telas na hora.

### 6. Resgate do Passe

- `voto/passe.js` vai no bundle do PokeIdle, opt-in por `hub_passe_auto`.
- Roda dentro de cada tela; `passe_proxima`/`passe_ultimo` ficam no bucket da tela (o shim
  roteia), entao cada conta tem seu proprio agendamento e status; `hub_passe_auto` e global.
- Ajustes: `tick` via `__ilHubEvery(TICK_MS, tick)`; continua respeitando modais abertos,
  botao `tem-premio`, retry de 30 min.

### 7. Seguranca e isolamento

- Bridge via `WebMessageListener` com origens permitidas por papel + checagem de
  `isMainFrame` no Java + ACL por papel no `HubStore`/handlers:
  - `pane`: le/escreve globais e **somente** as chaves por tela do proprio indice; nunca
    escolhe outro indice; `runtime.sendMessage` so acoes conhecidas; sem `tabs.*`.
  - `cockpit`: acessa globais e qualquer bucket de tela; `tabs.query`, `tabs.sendMessage`
    e `saveTextFile` permitidos.
- `addJavascriptInterface` fica so no fallback e exige token por carga (item 1).
- WebViews continuam com `setAllowFileAccess(false)`, mixed content bloqueado, sem popups;
  o Cockpit usa `WebViewAssetLoader` (origem https interna).
- Sem catalogo remoto de scripts; o bundle e fixo nos assets do APK.

### 8. Licenca, creditos e versionamento

- `THIRD_PARTY_NOTICES.md` no repo e `assets/hub/NOTICE.txt` no APK: PokeIdle Hub v1.0.5,
  autor joaovitorbogo, porte autorizado pelo autor em 26/12/2026; manter cabecalhos de
  comentario originais e adicionar nota de porte nos arquivos alterados.
- Versao 1.5.0 / `versionCode 9`; CHANGELOG, README, ARCHITECTURE, PRIVACY, DECISIONS
  (D-037), TASKS e HANDOFF atualizados.
- Build privado para o S20 FE com `br.com.artur.pokeafk` e `keys/s20fe-private.keystore`;
  `keystore.properties` restaurado para a chave publica depois. Sem push/tag/release.

## O que fica para o construtor

- Implementar `HubStore`, listener/bridge (WebMessageListener + fallback), `HubFiles`,
  `CockpitActivity`, `HubChromeClient`, `hub-cockpit.js` e a integracao em `MainActivity`
  (drawer com aba Hub, registro de clientes por tela, abertura do Cockpit).
- Copiar/adaptar os assets da extensao conforme acima e montar o bundle em Java.
- Ajustar strings pt/en e o layout do Cockpit na tela do S20 FE.
- Testes JVM (`HubStoreTest` para buckets/acl/atomicidade, `HubProtocolTest` para roteamento
  das ops, `GamesTest` se preciso) e validacao no aparelho (ver abaixo).
- Atualizar documentacao e registrar a decisao.

## Validacao

- JVM: `testDebugUnitTest lint` e `assembleRelease` locais.
- S20 FE (build privado, instalacao `-r` preservando 5 logins):
  - Aba Hub: toggles, intervalo, status por tela e persistencia apos reiniciar o app.
  - Injecao no PokeIdle: `window.__pokeidleHunt`, `window.__ilHubShim`,
    `window.__rateInjetadoNativamente`, UI do Auto Hunt/Auto capturar, `__ilHealth`
    respondendo e quadros avancando em standby; sem erros de console; subframe de outra
    origem (Turnstile) sem acesso ao objeto (`typeof IdleLuneHub === 'undefined'`).
  - Cockpit: abre em paisagem, carrega regras/saldo do storage, alteracao de regra chega
    nas 5 telas (onChanged), seletor de tela troca saldo/anuncios/logs sem misturar,
    exportar/importar JSON, voltar fecha.
  - Multi-conta: duas telas com saldos/anuncios diferentes no storage; cada uma le so o seu
    e o Cockpit mostra conforme o seletor; regras globais chegam a todas.
  - Auto capturar: ligar/desligar pela aba Hub reflete no checkbox do jogo; intervalo muda.
  - Potencial: ligar/desligar dinamicamente sem recarregar (quando na tela de colecao).
  - Passe: script carregado, toggle persiste, status por tela gravado; sem resgate real
    forcado no teste (esperar `tem-premio`).
  - Sem FATAL EXCEPTION no logcat; bateria/temperatura estaveis; app em foreground.

## Riscos e suposicoes

- `WebMessageListener` disponivel e objeto injetado antes dos scripts de document-start:
  suposto (injecao ocorre na criacao do documento); validar no S20 FE e cair no fallback
  com token se necessario.
- `addDocumentStartJavaScript` pode rodar em subframes; o guarda de frame principal evita
  duplicidade. Supoe-se que o jogo roda no frame principal.
- Timers em WebView oculta podem ser estrangulados; por isso os loops criticos usam rAF
  (`__ilHubEvery`), alimentado pelo pump do standby.
- O Cockpit foi desenhado para desktop; a escala/rolagem em paisagem sera ajustada no teste.
- `rotom_items_names`/`rotom_items_dynamic` sao atualizados por read-merge-set de cada tela;
  com 5 telas pode haver perda rara de uma entrada (os dados se repetem entre contas e o
  proximo evento reenvia). Aceito nesta fase; se incomodar, vira op atomica no `HubStore`.
- Tamanho do bundle (~350 KB) em `addDocumentStartJavaScript`: se houver limite pratico,
  dividir em 2–3 chamadas mantendo a ordem.
