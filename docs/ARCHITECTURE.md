# Arquitetura

O Idle Lune é um app Android de arquivo único, em Java puro, com uma única dependência de
runtime (`androidx.webkit:webkit`). Não há backend nem SDK de terceiros.

## Componentes

| Arquivo | Papel |
|---------|-------|
| `MainActivity.java` | Activity única: cria e gerencia as WebViews, os perfis, o drawer, o ciclo de vida e o pump nativo |
| `Games.java` | Constantes e utilitários de URL puros (sem Android): canonicalização HTTPS, hosts permitidos, regras de origem, nomes de perfil e chaves de preferências |
| `KeepAliveService.java` | Serviço de primeiro plano com wake lock parcial (`IdleLune:telas`) e notificação persistente |
| `BootReceiver.java` | Best-effort no `BOOT_COMPLETED`: inicia o serviço e tenta abrir a activity |
| `HealthView.java` | Aba Saúde do drawer: temperatura, bateria, estado térmico, FPS e tempo online |
| `Ui.java` | Paleta e fábricas de views do tema Painel Noturno |
| `assets/standby.js` | Script injetado em document-start nas origens permitidas: teto de 30 fps, loop a 2 Hz na espera, bloqueio de eventos de pausa/foco e medição de FPS |

## Telas e isolamento

- `panes` (1..8) define quantas WebViews existem. Cada uma carrega a URL salva em `url_<i>`.
- Quando `WebViewFeature.MULTI_PROFILE` está disponível, cada WebView recebe um perfil
  próprio (`pane0`..`pane7`), isolando cookies/localStorage/IndexedDB. Sem suporte, as telas
  compartilham o login e o drawer mostra um aviso.
- Apenas a tela ativa fica `VISIBLE`; as demais ficam `GONE` e com o loop em espera.

## Controle de quadros (`standby.js`)

- Origem: `WebViewCompat.addDocumentStartJavaScript` com regras `https://host` e
  `https://*.host` do catálogo e do site configurado na tela (nunca `*`). Ao trocar a URL, as
  novas regras são registradas; o próprio script ignora injeção duplicada.
- Tela ativa: `requestAnimationFrame` entrega no máximo ~30 quadros por segundo.
- Tela em espera: se o vsync nativo para por mais de 300 ms, os callbacks pendentes são
  chamados por timer a cada 500 ms (2 Hz); `document.visibilityState`/`hidden`,
  `hasFocus` e eventos de pausa são ajustados para o jogo não pausar; `AudioContext` é
  suspenso e mídias ficam mudas.
- `window.__ilStandby(true|false)` alterna o estado; `window.__ilTakeFps()` devolve o FPS
  médio desde a última chamada (usado pela aba Saúde).
- `window.__ilPump()` expõe a mesma bomba de 2 Hz para ser chamada de fora da página.

## Pump nativo e limites do background

- O Chromium congela os timers JS da página quando a Activity perde a visibilidade
  (HOME ou tela apagada): rAF para em ~30 s e `setInterval`/Worker em ~60 s. O
  `evaluateJavascript` nativo continua executando mesmo assim.
- `MainActivity` mantém um `Handler` na main thread que, a cada 400 ms, chama
  `window.__ilPump()` em todas as WebViews (de `onStart` a `onDestroy`). Na tela ativa o
  pump é no-op (`standby=false`); nas telas em espera ele entrega o loop de 2 Hz e evita
  que os timers nativos delas sejam throttlados.
- Limite conhecido: com a Activity invisível (minimizada ou tela apagada), o Chromium
  também congela as tarefas de rede do renderer (respostas de `fetch`, eventos de
  `WebSocket`) após ~60 s — só o JS chamado por `evaluateJavascript` roda. Jogos locais
  (simulação via rAF, como o Valor Idle) continuam evoluindo com o pump; jogos dirigidos
  pelo servidor (PokeIdle I.O) param de receber atualizações e congelam. Para esses, o app
  precisa ficar aberto em primeiro plano (modo 24/7, tela sempre ligada).

## Ciclo de vida e 24/7

- Toggle global **Modo AFK 24/7** no drawer (preferência `afk_24_7`, padrão `true`): ligado,
  aplica `FLAG_KEEP_SCREEN_ON` na janela; desligado, remove o flag e a tela segue o tempo de
  bloqueio do aparelho. A escolha é persistida e reaplicada no `onCreate`.
- Desligado, o app também limpa `setKeepScreenOn` das views (inclusive WebViews) quando a
  página pede Screen Wake Lock (o PokeIdle pede): sem isso o `ViewRootImpl` re-adiciona
  `FLAG_KEEP_SCREEN_ON` e a tela não dorme. A limpeza roda ao desligar e a cada 400 ms no
  pump nativo.
- O brilho da janela não é sobrescrito (segue o brilho do aparelho).
- `onStart`/`onStop` acordam/colocam em espera a tela exibida.
- `KeepAliveService` é iniciado em `onCreate`/`onResume` e mantém o processo vivo; é
  `START_STICKY` e usa notificação em canal de baixa importância.
- Se o processo de renderização de uma WebView morrer (OOM/crash), `onRenderProcessGone`
  recria a tela na mesma posição e perfil.

## Navegação e segurança

- `MIXED_CONTENT_NEVER_ALLOW`, sem acesso a `file://`/`content://`, sem popups automáticos,
  sem múltiplas janelas, Safe Browsing ativado, depuração remota da WebView desligada no
  código.
- `shouldOverrideUrlLoading`: permanece no app para hosts do catálogo e para o host (e
  subdomínios) da URL configurada na tela; `http` é promovido a `https`; outros hosts abrem
  no navegador do sistema; esquemas não HTTP(S) são ignorados.
- A URL personalizada passa por `Games.canonicalizeHttps` (somente HTTPS, sem userinfo,
  host válido, porta 1..65535).
- Sem `addJavascriptInterface` e sem chamadas de rede em Java além do carregamento das
  páginas.

## Preferências

- `idlelune_prefs`: `panes`, `active`, `url_<i>`, `handle_y`. Uma migração única copia os
  valores de `pokeafk_prefs` (nome usado na versão privada anterior) se necessário.
- Perfis de WebView: `pane0`..`pane7` (mantidos entre versões para preservar logins).

## Build

- AGP 8.13.2, Gradle 8.14.9 (wrapper), `compileSdk 36`, `targetSdk 33`, `minSdk 28`, Java 17.
- Release: R8 + `shrinkResources`; sem `keystore.properties` o APK sai sem assinatura.
- `applicationId` padrão `app.idlelune`, sobrescrito por `-PappId=` ou `appId` no
  `keystore.properties` local.
- Testes JVM em `app/src/test` cobrem `Games.java`.
