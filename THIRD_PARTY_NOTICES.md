# Avisos de terceiros

O Idle Lune é licenciado sob a licença MIT (veja `LICENSE`). Ele usa as seguintes
bibliotecas de terceiros:

## Runtime

- **AndroidX WebKit** (`androidx.webkit:webkit:1.18.0`) — Copyright The Android Open Source
  Project — licença Apache License 2.0.
  https://developer.android.com/jetpack/androidx/releases/webkit
- Dependências transitivas do AndroidX (core, annotation, lifecycle, etc.) — licença Apache
  License 2.0.

O texto da Apache License 2.0 está disponível em
https://www.apache.org/licenses/LICENSE-2.0 e é incluído nos artefatos AAR/Maven originais.

## PokeIdle Hub (porte embutido)

- **PokeIdle Hub v1.0.5** — extensão Chrome `knojfddobegkclaiiikgbihdbbagdaoc`, autoria de
  **joaovitorbogo**. O porte e a adaptação embutidos no Idle Lune foram autorizados pelo autor
  em 26/12/2026 (conforme informado pelo usuário).
- Arquivos derivados em `app/src/main/assets/hub/`: `hook.js`, `game.js`, `ritmo.js`,
  `engine.js`, `geo.js`, `ui.js`, `auto.js`, `items_db.js`, `injected.js`, `capture.js`,
  `potencial.js`, `rate.js`, `mercado.js`, `passe.js`, `hub-boot.js`, `ui.css`,
  `potencial.css`, `rate.css`, `cockpit.html` e `cockpit.js`.
- Modificações feitas no porte: execução em document-start (bundle nativo único, sem
  `chrome.scripting`/`getURL`), loops críticos via `requestAnimationFrame` do shim
  (`__ilHubEvery`/`__ilHubAfter`/`__ilHubCancel`), remoção do bloco anti-inatividade e das
  auto-injeções, Potencial ligado/desligado dinamicamente, bridge `chrome.storage`/`runtime`/
  `tabs` sobre o protocolo nativo do Idle Lune, exportação da configuração do Cockpit por
  `saveTextFile` nativo (sempre com `rotom_sniper_rules`/`rotom_sniper_config`/
  `rotom_sniper_enabled` preenchidos, para o arquivo exportado poder ser reimportado), VIP do
  Cockpit lido pelo valor booleano, limpeza de logs do Sniper restrita à tela selecionada e
  avisos do Sniper (HUD) exibidos em pílula compacta nativa do app (`ui.notify`), com
  fallback in-page compacto de uma linha.
- A licença original não foi declarada explicitamente pela extensão; o código de terceiros é
  mantido com crédito e seu uso fica restrito ao que foi autorizado pelo autor.
- `hub-shim.js`, `hub-cockpit.js`, `HubStore`, `HubPersistence`, `HubProtocol`, `HubRuntime`,
  `HubBundle`, `HubJs` e `CockpitActivity` são código próprio do Idle Lune (MIT).
- Não foram portados: voto automático (`voto/jogo.js`, `voto/idlehub.js`), `background.js`,
  `popup.*`, `loja/` e ícones.

## Testes

- **JUnit 4** (`junit:junit:4.13.2`) — licença Eclipse Public License 1.0.
  https://github.com/junit-team/junit4

## Marcas e serviços citados

PokeIdle I.O, Valor Idle e outros nomes de jogos ou marcas citados pertencem aos seus
respectivos donos. O Idle Lune não é afiliado, patrocinado ou endossado por eles; o catálogo
apenas aponta para os sites públicos escolhidos pelo usuário.
