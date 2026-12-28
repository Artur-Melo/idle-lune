# Changelog

Todas as mudanças relevantes deste projeto são registradas aqui.
O formato segue [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e o projeto usa
[Versionamento Semântico](https://semver.org/lang/pt-BR/).

## [1.5.1] — 2026-12-28

### Rotom Sniper: avisos compactos
- Os avisos do Rotom Sniper (disparo de compra, disparo agendado, compra confirmada ou
  recusada, captura, anúncio publicado/cancelado, saldo insuficiente etc.) deixam de ser
  cartões grandes empilhados sobre o jogo e viram uma **pílula de uma linha** no topo do
  Idle Lune (na faixa acima do cabeçalho do jogo): indicador colorido por tipo, texto com reticências, desaparecimento automático
  (~2,8 s) e **sem bloquear toques**.
- A pílula aparece na tela ativa mesmo quando o disparo veio de outra tela (mostra o nome da
  tela de origem, ex.: `Tela 2 · DISPARANDO COMPRA · Comprando 8x ...`).
- Nova operação de bridge `ui.notify` (somente telas PokeIdle; o Cockpit não dispara), com
  texto higienizado para uma linha e tamanho limitado; o shim expõe `window.__ilHub.notify`.
- Fallback in-page compacto (uma linha no topo, até dois avisos, sem bloquear toques)
  quando a bridge não está disponível.
- Mensagem de "DISPARO AGENDADO" encurtada (`<item> libera em Ns (#id)`); os detalhes
  completos continuam nos logs do Sniper no Cockpit.

## [1.5.0] — 2026-12-26

### PokeIdle Hub portado (com crédito ao autor)
- Porte embutido do **PokeIdle Hub v1.0.5** (extensão de joaovitorbogo, porte autorizado
  pelo autor; veja `THIRD_PARTY_NOTICES.md`): **Auto capturar**, **Auto Hunt**, **Rotom
  Sniper** (com **Cockpit** próprio em paisagem e seletor de tela), **Potencial**, `/rate` e
  **Resgate do Passe** (opt-in, padrão desligado).
- **Aba "Hub"** no menu: toggles de Auto capturar, Potencial e Resgate do Passe, intervalo do
  Auto capturar (150–5000 ms, passo de 50 ms), status do Passe por tela (último resgate e
  próxima tentativa) e botão para abrir o Cockpit.
- **Cockpit do Rotom Sniper** em atividade própria (paisagem, barra Voltar + título):
  WebView local via `WebViewAssetLoader`, exportar/importar configuração JSON (exporta para
  `Download/IdleLune/`), saldo, anúncios, logs do Sniper e regras por tela.
- **Dados separados por tela** (saldo, anúncios, logs do Sniper, Passe) e **globais**
  (toggles, regras do Sniper, catálogos), persistidos em `hub_storage.json` (escrita atômica
  com debounce).
- Bridge própria: `WebMessageListener` restrito às origens do PokeIdle e do Cockpit, com
  fallback `addJavascriptInterface` + token aleatório por tela; scripts injetados só nas telas
  do PokeIdle (document-start).
- **Voto automático fica fora** desta versão (sem `voto/*`, sem acesso a `idlehub.io`).
- Scripts `standby.js`, dados existentes, perfis e logins preservados.

### Testes e documentação
- Testes JVM novos para `HubJson`, `HubStore`, `HubPersistence`, `HubProtocol`, `HubBundle` e
  `HubJs`; textos pt/en novos; README, ARCHITECTURE, PRIVACY, THIRD_PARTY_NOTICES e D-037.

## [1.4.0] — 2026-12-26

### Vigia automático e recuperação
- Novo vigia (`WatchdogPolicy`) rodando a cada 1 s no drawer: sonda as telas online com
  `__ilHealth` e considera a tela travada após 3 leituras seguidas sem quadros novos com
  quadros pendentes; timeout de carga de 45 s; falhas de rede, HTTP 5xx/408/429 e crash do
  renderer reiniciam a tela com backoff exponencial de 5 s até 120 s.
- Telas em espera de nova tentativa voltam imediatamente quando a rede retorna
  (`ConnectivityManager.NetworkCallback`) ou quando o temporizador vence; cada linha mostra
  o status e os segundos restantes.
- Crash repetido do renderer (3 em 60 s) entra em backoff em vez de recarregar em loop.

### Modos de desempenho
- Novo seletor **Desempenho** no menu, com três modos globais persistidos (`perf_mode`):
  **Econômico** (15 fps na tela ativa, espera a 1 Hz, pump 800 ms), **Equilibrado** (30 fps,
  2 Hz, 400 ms) e **Desempenho** (60 fps, 3 Hz, 250 ms). O teto de FPS e o ritmo do pump e
  da espera seguem o modo escolhido; a aba Saúde mostra o teto atual.

### Pausa individual de telas
- Ícone de pausar/retomar em cada linha da aba Telas. A pausa fica salva (`paused_<i>`),
  descarrega a WebView e impede pump, sondas e carga até retomar; retomar recarrega a URL
  configurada da tela.

### Nomes e status por tela
- Renomear tela (até 24 caracteres; vazio volta para "Tela N") pelo ícone de editar, toque
  longo na linha ou botão na aba Telas (`name_<i>`).
- Cada linha mostra o status em tempo real — Online, Carregando, Pausada ou falha com
  contagem para nova tentativa — com indicador colorido.

### Alertas de saúde
- Novo toggle **Alertas de saúde** (`health_alerts`, padrão ligado) com canal de notificação
  `alerts`: avisa aparelho quente (≥ 43,0 °C ou estado térmico severo), carga interrompida
  (3 checagens seguidas na tomada sem carregar), tela sem resposta e tela que não carrega
  após 3 tentativas.
- Aviso "Tela pausada" no lugar do jogo quando a tela ativa está pausada.

### Silenciar tudo
- Novo toggle **Silenciar tudo** (`mute_all`): silencia o áudio de todas as WebViews,
  inclusive a tela ativa (a tela em espera já era muda).

### Testes e documentação
- Testes JVM novos para `PerfMode`, `WatchdogPolicy` e `HealthRules`; textos pt/en
  atualizados; README, ARCHITECTURE, PRIVACY e DECISIONS atualizados.

## [1.3.3] — 2026-12-24

### Interface
- Corrigido o visual do switch do **Modo AFK 24/7**: trilho em formato de pílula (retângulo
  com cantos arredondados de raio = metade da altura) em vez de elipse esticada, e polegar
  circular com folga nas bordas.

## [1.3.2] — 2026-12-24

### Modo AFK 24/7
- Novo botão toggle **Modo AFK 24/7** no menu lateral (visível nas abas Telas e Saúde): ligado,
  mantém a tela acesa mesmo sem interação (`FLAG_KEEP_SCREEN_ON`); desligado, a tela segue o
  tempo de bloqueio do aparelho.
- A escolha fica salva nas preferências (`afk_24_7`, padrão ligado) e é reaplicada ao abrir o app.
- Com o modo desligado, o app também limpa pedidos de `keepScreenOn` feitos pelas páginas
  (ex.: Screen Wake Lock do PokeIdle), para a tela realmente apagar pelo tempo do aparelho.
- Textos em português e inglês; README e ARCHITECTURE atualizados.

## [1.3.1] — 2026-12-23

### Modo 24/7
- Removido o controle automático de brilho da janela (brilho 0 no app e 0,8 com o menu aberto).
  A janela agora segue o brilho do aparelho e o app não sobrescreve mais o brilho exibido.
  `FLAG_KEEP_SCREEN_ON` continua mantendo a tela acesa.

### WebViews e segundo plano
- Pump nativo de quadros (`window.__ilPump` chamado por um `Handler` a cada 400 ms) para as
  telas em espera: o loop a 2 Hz continua mesmo quando o Chromium limita os timers da página, e
  as telas em espera são atendidas também com o app em primeiro plano.
- Limite conhecido: com a Activity invisível (app minimizado ou tela apagada), o Chromium
  congela eventos de rede da página (`WebSocket`/`fetch`) após ~1 min; jogos locais (Valor Idle)
  continuam evoluindo, jogos via servidor (PokeIdle I.O) param até o app voltar para frente.

### Interface e documentação
- Texto da alça do menu e documentação (README e ARCHITECTURE) atualizados.

## [1.3.0] — 2026-12-22

Primeira versão pública do repositório (evolução da versão privada 1.2.0).

### Identidade
- Nome de exibição **Idle Lune** (label, drawer, notificação).
- Namespace Java `app.idlelune`; `applicationId` público `app.idlelune`, configurável no build
  local via `-PappId=...` ou `keystore.properties` (`appId=...`).
- Preferências migradas uma única vez do nome anterior (`pokeafk_prefs` → `idlelune_prefs`);
  os nomes de perfil da WebView (`pane0`..`pane7`) foram mantidos para preservar logins.
- Resquícios da marca anterior e de terceiros removidos do código, scripts e assets.

### Segurança
- WebView endurecida: `MIXED_CONTENT_NEVER_ALLOW`, sem acesso a arquivos/content URLs, sem
  abertura automática de janelas, Safe Browsing ativado.
- `standby.js` injetado apenas nas origens do catálogo e no site configurado na tela (nunca
  em `*`).
- URL personalizada validada e convertida para HTTPS; URL inválida mostra aviso em vez de
  cair silenciosamente em outro site.
- Navegação mantém no app os hosts do catálogo e o site configurado (e subdomínios); `http`
  é promovido para `https`.
- Recuperação automática da tela quando o processo de renderização da WebView é encerrado.
- Permissão `ACCESS_NETWORK_STATE` removida (não era usada).
- Backup/transferência de dados explicitamente desabilitados (`allowBackup=false` +
  `dataExtractionRules`).

### Interface
- Todos os textos da interface movidos para `strings.xml`, com tradução em inglês.
- Confirmação antes de "Mesmo jogo em todas" e feedback ao aplicar.
- Versão do app exibida no rodapé do menu.

### Build e qualidade
- Gradle wrapper 8.14.9 incluído.
- `lint` com `abortOnError` e `checkReleaseBuilds` ativados; R8 (`minifyEnabled`) e
  `shrinkResources` ativados no release.
- Release sem keystore gera APK sem assinatura (não cai mais para a chave de debug).
- Licenças `META-INF/LICENSE*`/`NOTICE*` preservadas no empacotamento.
- Testes unitários JVM para normalização/validação de URL, hosts e regras de origem.
- CI no GitHub Actions (testes, lint, debug e release) e Dependabot.
- Workflow de release por tag (`v*`) publica APK assinado (`app.idlelune`) e `.sha256` na aba Releases.

## Versões anteriores (privadas)

- **1.2.0** — renomeação de exibição para Idle Lune.
- **1.1.0** — aba Saúde, perfis isolados, catálogo com Valor Idle e URL personalizada.
- **1.0.0** — núcleo AFK: até 4 telas, modo 24/7, serviço de primeiro plano.
