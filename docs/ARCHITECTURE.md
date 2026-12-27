# Arquitetura

O Idle Lune é um app Android de arquivo único, em Java puro, com uma única dependência de
runtime (`androidx.webkit:webkit`). Não há backend nem SDK de terceiros.

## Componentes

| Arquivo | Papel |
|---------|-------|
| `MainActivity.java` | Activity única: cria e gerencia as WebViews, os perfis, o drawer, o ciclo de vida, o pump nativo e o vigia |
| `Games.java` | Constantes e utilitários de URL puros (sem Android): canonicalização HTTPS, hosts permitidos, regras de origem, nomes de perfil e chaves de preferências |
| `PerfMode.java` | Modos de desempenho (Econômico/Equilibrado/Desempenho): teto de FPS da tela ativa, passo da espera e intervalo do pump |
| `WatchdogPolicy.java` | Regras puras do vigia: backoff exponencial, timeout de carga, detecção de travamento e janela de crash |
| `HealthRules.java` | Regras puras dos alertas: temperatura/estado térmico e carga interrompida |
| `PaneStatus.java` | Estados de tela: `LOADING`, `ONLINE`, `RETRY_WAIT`, `PAUSED` |
| `AlertCenter.java` | Canal e notificações locais de saúde (canal `alerts`) |
| `KeepAliveService.java` | Serviço de primeiro plano com wake lock parcial (`IdleLune:telas`) e notificação persistente |
| `BootReceiver.java` | Best-effort no `BOOT_COMPLETED`: inicia o serviço e tenta abrir a activity |
| `HealthView.java` | Aba Saúde do drawer: temperatura, bateria, estado térmico, FPS (com o teto do modo) e tempo online |
| `Ui.java` | Paleta e fábricas de views do tema Painel Noturno |
| `assets/standby.js` | Script injetado em document-start nas origens permitidas: teto de FPS e passo da espera configuráveis, bloqueio de eventos de pausa/foco, pausa/mudo, medição de FPS e sonda de saúde |

## Telas e isolamento

- `panes` (1..8) define quantas WebViews existem. Cada uma carrega a URL salva em `url_<i>`.
- Quando `WebViewFeature.MULTI_PROFILE` está disponível, cada WebView recebe um perfil
  próprio (`pane0`..`pane7`), isolando cookies/localStorage/IndexedDB. Sem suporte, as telas
  compartilham o login e o drawer mostra um aviso.
- Apenas a tela ativa fica `VISIBLE`; as demais ficam `GONE` e com o loop em espera.
- Cada tela pode ser renomeada (`name_<i>`, até 24 caracteres; vazio cai em "Tela N") e
  pausada (`paused_<i>`). Tela pausada tem a WebView descarregada (`about:blank`), não
  recebe pump nem sondas e não é carregada; ao retomar, recarrega a URL configurada da tela.
- O drawer mostra por linha o status em tempo real (`PaneStatus`): Online, Carregando,
  Pausada ou falha com contagem para a nova tentativa, além de ícones de editar e pausar.

## Controle de quadros (`standby.js`)

- Origem: `WebViewCompat.addDocumentStartJavaScript` com regras `https://host` e
  `https://*.host` do catálogo e do site configurado na tela (nunca `*`). Ao trocar a URL, as
  novas regras são registradas; o próprio script ignora injeção duplicada.
- Tela ativa: `requestAnimationFrame` entrega no máximo `perfMode.activeFps` quadros por
  segundo (15/30/60 conforme o modo de desempenho).
- Tela em espera: se o vsync nativo para por mais de 300 ms, os callbacks pendentes são
  chamados por timer a cada `perfMode.standbyStepMs` (1000/500/333 ms = 1/2/3 Hz);
  `document.visibilityState`/`hidden`, `hasFocus` e eventos de pausa são ajustados para o
  jogo não pausar; `AudioContext` é suspenso e mídias ficam mudas.
- `window.__ilConfig(fpsCap, stepMs)` configura o teto de FPS e o passo da espera;
  `window.__ilMute(true|false)` silencia todas as mídias da página (toggle Silenciar tudo);
  `window.__ilPause(true|false)` suspende o loop da página quando a tela é pausada.
- `window.__ilStandby(true|false)` alterna o estado de espera; `window.__ilTakeFps()` devolve
  o FPS médio desde a última chamada (usado pela aba Saúde);
  `window.__ilHealth()` devolve `"frames,pending,standby,paused,muted"` para o vigia;
  `window.__ilPump()` expõe a mesma bomba de Hz para ser chamada de fora da página.

## Pump nativo e limites do background

- O Chromium congela os timers JS da página quando a Activity perde a visibilidade
  (HOME ou tela apagada): rAF para em ~30 s e `setInterval`/Worker em ~60 s. O
  `evaluateJavascript` nativo continua executando mesmo assim.
- `MainActivity` mantém um `Handler` na main thread que chama `window.__ilPump()` em todas
  as WebViews não pausadas a cada `perfMode.pumpIntervalMs` (800/400/250 ms conforme o modo
  de desempenho). O pump é ativado em `onStart` e só é cancelado em `onDestroy` — não para
  em `onStop`. Na tela ativa o pump é no-op (`standby=false`); nas telas em espera ele
  entrega o loop na cadência do modo e evita que os timers nativos delas sejam throttlados.
- Limite conhecido: com a Activity invisível (minimizada ou tela apagada), o Chromium
  também congela as tarefas de rede do renderer (respostas de `fetch`, eventos de
  `WebSocket`) após ~60 s — só o JS chamado por `evaluateJavascript` roda. Jogos locais
  (simulação via rAF, como o Valor Idle) continuam evoluindo com o pump; jogos dirigidos
  pelo servidor (PokeIdle I.O) param de receber atualizações e congelam. Para esses, o app
  precisa ficar aberto em primeiro plano (modo 24/7, tela sempre ligada).

## Vigia automático e recuperação

- A cada 1 s (`Handler` na main thread), `WatchdogPolicy` avalia as telas não pausadas.
- Sonda: telas `ONLINE` recebem `window.__ilHealth()` (a cada ciclo; timeout de resposta de
  12 s, sonda a cada 4 s quando aplicável). Se há quadros pendentes e nenhum quadro novo por
  3 leituras seguidas, a tela é considerada travada — desde que a página tenha suporte ao
  script de espera.
- Timeout de carga: se a tela ficar `LOADING` por mais de 45 s, falha como timeout.
- Falhas de rede (incluindo erro de main frame, ignorando `ERR_ABORTED`/`ERR_UNSUPPORTED_SCHEME`),
  HTTP 5xx/408/429 e crash do renderer levam a `RETRY_WAIT` com backoff exponencial de 5 s
  até 120 s (`WatchdogPolicy.retryDelayMs`). `onReceivedHttpError` só trata o main frame e
  códigos transitórios; o restante segue a navegação normal.
- `onRenderProcessGone` recria a WebView no mesmo índice; se ocorrerem 3 crashes em 60 s,
  a tela entra em backoff (`ISSUE_CRASHED`) em vez de recriar em loop.
- `ConnectivityManager.NetworkCallback` (main thread via `watchdogHandler`) dispara
  retentativa imediata de todas as telas em `RETRY_WAIT` quando a rede volta.
- Alertas de saúde (`health_alerts`): canal `alerts`; aparelho quente a partir de 43,0 °C ou
  estado térmico severo; carga interrompida após 3 checagens seguidas na tomada sem
  carregar; telas sem resposta (STALLED/UNRESPONSIVE/TIMEOUT/CRASHED) e telas que não
  carregam após 3 tentativas (rede/HTTP). Cooldowns de 15/30 min evitam repetição.

## Ciclo de vida e 24/7

- Toggle global **Modo AFK 24/7** no drawer (preferência `afk_24_7`, padrão `true`): ligado,
  aplica `FLAG_KEEP_SCREEN_ON` na janela; desligado, remove o flag e a tela segue o tempo de
  bloqueio do aparelho. A escolha é persistida e reaplicada no `onCreate`.
- Desligado, o app também limpa `setKeepScreenOn` das views (inclusive WebViews) quando a
  página pede Screen Wake Lock (o PokeIdle pede): sem isso o `ViewRootImpl` re-adiciona
  `FLAG_KEEP_SCREEN_ON` e a tela não dorme. A limpeza roda ao desligar e a cada 400 ms no
  pump nativo.
- O brilho da janela não é sobrescrito (segue o brilho do aparelho).
- `onStart`/`onStop` acordam/colocam em espera a tela exibida e reaplicam o estado de cada
  tela (config do modo, mudo, pausa e standby). O pump nativo não para em `onStop`.
- `KeepAliveService` é iniciado em `onCreate`/`onResume` e mantém o processo vivo; é
  `START_STICKY` e usa notificação em canal de baixa importância.
- Toggles gerais no drawer: **Modo AFK 24/7**, **Silenciar tudo** e **Alertas de saúde**,
  além do seletor **Desempenho** (persistido). Alterações são aplicadas na hora a todas as
  telas.
- Se o processo de renderização de uma WebView morrer (OOM/crash), `onRenderProcessGone`
  recria a tela na mesma posição e perfil (com janela de crashes para evitar loop).

## Navegação e segurança

- `MIXED_CONTENT_NEVER_ALLOW`, sem acesso a `file://`/`content://`, sem popups automáticos,
  sem múltiplas janelas, Safe Browsing ativado, depuração remota da WebView desligada no
  código.
- `shouldOverrideUrlLoading`: permanece no app para hosts do catálogo e para o host (e
  subdomínios) da URL configurada na tela; `http` é promovido a `https`; outros hosts abrem
  no navegador do sistema; esquemas não HTTP(S) são ignorados.
- A URL personalizada passa por `Games.canonicalizeHttps` (somente HTTPS, sem userinfo,
  host válido, porta 1..65535).
- Sem `addJavascriptInterface` e sem requisições HTTP em Java; a única API de rede nativa é
  o monitor de conectividade do sistema (`NetworkCallback`, permissão
  `ACCESS_NETWORK_STATE`) usado para retentar telas quando a rede volta.

## Hub (PokeIdle Hub portado)

- **`HubStore` / `HubPersistence`**: estado do Hub em `filesDir/hub_storage.json`, com bucket
  `global` (toggles, regras do Sniper, catálogos) e `panes[0..7]` (saldo, anúncios, logs do
  Sniper, Passe e afins), whitelist de chaves (`enabled`, `intervalMs`, prefixos `rotom_`,
  `pip_`, `hub_`, `passe_`), escrita atômica (tmp + fsync + rename) com debounce de 250 ms e
  `flush` em `onStop`/`onDestroy`; arquivo corrompido é preservado como `.bad`. A gravação de
  `rotom_sniper_rules` usa `ruleBought` atômico.
- **`HubProtocol`** (sem Android, testável em JVM): ops `storage.get/set/remove/clear`,
  `runtime.sendMessage`, `tabs.query/sendMessage`, `sniper.ruleBought`,
  `cockpit.saveTextFile`, `cockpit.setPane` e `ping`, com ACL por papel: o Pane fica restrito
  ao bucket da própria tela; o Cockpit escolhe a tela pelo campo `pane` (0..255). Broadcasts
  globais saem antes dos broadcasts por tela.
- **`HubRuntime`** (singleton do processo): registra `WebMessageListener` `IdleLuneHub`
  restrito a `https://pokeidle.io` (telas) e `https://appassets.androidplatform.net`
  (Cockpit); rejeita `!isMainFrame` e reconfere `sourceOrigin`. Sem suporte ao recurso, cai
  para `addJavascriptInterface` `IdleLuneHubFallback` com token aleatório de 32 hex por tela
  (comparação em tempo constante). Entrega broadcasts `{type:"storage", pane, changes}` via
  `evaluateJavascript` sempre na thread principal. Expõe ainda `tabsQuery` (ordenado por
  índice: `{id, url, active, title}`), `tabsSendMessage` (via
  `window.__ilHub.dispatchRawRuntimeMessage`), `saveTextFile` e os controles da aba Hub
  (`setGlobal`, `resetPasseProxima`, `setChangeListener`).
- **`HubBundle`**: monta um bundle único (`hub-shim.js` + correções + JS/CSS do Hub)
  registrado em document-start por `MainActivity.installHubScripts` apenas para hosts
  `pokeidle.io`/`*.pokeidle.io`; o próprio bundle tem guarda de frame principal e executa
  core/idle em IIFE. Loops críticos usam `requestAnimationFrame` via
  `__ilHubEvery`/`__ilHubAfter`/`__ilHubCancel`; `__ilHub` expõe storage/runtime/tabs e
  `setPane`. `standby.js` continua separado e inalterado.
- **`CockpitActivity`**: atividade própria em paisagem (`sensorLandscape`), barra Voltar +
  título, WebView endurecida servindo `assets/hub/cockpit.html` por `WebViewAssetLoader` em
  `https://appassets.androidplatform.net`; `hub-token.js` é interceptado em
  `shouldInterceptRequest` para entregar o token do fallback (ou `null` no WebMessage).
  `WebChromeClient` cuida de alert/confirm/prompt e do seletor de arquivo (importar JSON);
  exportar grava em `Download/IdleLune/` via `MediaStore.Downloads` (API 29+) ou em
  `getExternalFilesDir(DOWNLOADS)/IdleLune` (API 28). Seletor de tela em `hub-cockpit.js`
  chama `chrome.tabs.query` e `__ilHub.setPane`, recarregando os dados da tela.
- **Aba Hub nativa** (`MainActivity.buildHubTab`): Auto capturar (`enabled`), intervalo
  (`intervalMs`, 150–5000 ms), Potencial (`hub_potencial`), Resgate do Passe
  (`hub_passe_auto`, opt-in) e status por tela (`passe_ultimo`/`passe_proxima`). O
  `changeListener` do runtime atualiza a aba aberta com throttle de 400 ms.
- **Chaves por tela x globais:** saldo, anúncios, logs do Sniper e Passe são por tela;
  toggles, regras do Sniper e catálogos são globais. Voto automático (`voto/*`,
  `idlehub.io`) não foi portado.

## Preferências

- `idlelune_prefs`: `panes`, `active`, `url_<i>`, `handle_y`, `afk_24_7`, `perf_mode`,
  `mute_all`, `health_alerts`, `name_<i>`, `paused_<i>`. Uma migração única copia os
  valores de `pokeafk_prefs` (nome usado na versão privada anterior) se necessário.
- Perfis de WebView: `pane0`..`pane7` (mantidos entre versões para preservar logins).

## Build

- AGP 8.13.2, Gradle 8.14.9 (wrapper), `compileSdk 36`, `targetSdk 33`, `minSdk 28`, Java 17.
- Release: R8 + `shrinkResources`; sem `keystore.properties` o APK sai sem assinatura.
- `applicationId` padrão `app.idlelune`, sobrescrito por `-PappId=` ou `appId` no
  `keystore.properties` local.
- Testes JVM em `app/src/test` cobrem `Games.java`, `PerfMode.java`, `WatchdogPolicy.java`,
  `HealthRules.java`, `HubJson.java`, `HubStore.java`, `HubPersistence.java`,
  `HubProtocol.java`, `HubBundle.java` e `HubJs.java`.
