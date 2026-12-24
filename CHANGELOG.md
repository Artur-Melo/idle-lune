# Changelog

Todas as mudanças relevantes deste projeto são registradas aqui.
O formato segue [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e o projeto usa
[Versionamento Semântico](https://semver.org/lang/pt-BR/).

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
