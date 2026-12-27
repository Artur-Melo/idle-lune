# Privacidade

O Idle Lune foi feito para rodar localmente no seu aparelho.

## O que o app coleta

**Nada.** O app não possui contas, telemetria, analytics, anúncios, crash reporting remoto
nem servidor próprio. Nenhum dado é enviado ao desenvolvedor.

## O que fica no aparelho

- **Preferências**: quantidade de telas, tela ativa, URLs escolhidas, posição da alça,
  nomes das telas, telas pausadas, modo de desempenho, mudo geral e alertas de saúde.
- **Dados das WebViews**: cookies, localStorage, IndexedDB e cache dos sites que você abrir,
  separados por perfil de tela (`pane0`, `pane1`, ...). Eles servem para manter suas sessões
  nos jogos e ficam armazenados na área privada do app.
- **Estado do Hub (PokeIdle Hub portado)**: preferências das automações (toggles, intervalo,
  regras do Sniper, catálogos) e dados por tela do jogo (saldo, anúncios, logs do Sniper e
  status do Passe) em `hub_storage.json`, no armazenamento privado do app. A exportação da
  configuração do Cockpit só acontece por ação explícita do usuário e vai para
  `Download/IdleLune/` (ou para a pasta privada de downloads do app no Android 9).
- **Logs do sistema**: o app escreve logs técnicos no logcat do Android (visíveis apenas
  com ADB/depuração), sem senhas ou cookies.

Nada disso é sincronizado com nuvem: `allowBackup=false` e as regras de extração de dados
excluem backup e transferência entre aparelhos.

## Rede

O app acessa a internet apenas para carregar os sites que você configurar (por padrão
PokeIdle I.O e Valor Idle) dentro da WebView. Imagens/sprites continuam vindo de
`pokeidle.io` dentro do jogo. O Cockpit do Rotom Sniper é servido localmente
(`appassets.androidplatform.net`). Nada é enviado a servidores do Idle Lune; `idlehub.io` e o
voto automático não são acessados. Os sites de terceiros têm suas próprias políticas de
privacidade e cookies, fora do controle do Idle Lune.

## Permissões

| Permissão | Para que serve |
|-----------|----------------|
| `INTERNET` | carregar os sites dos jogos |
| `ACCESS_NETWORK_STATE` | saber quando a rede volta para tentar recarregar telas que falharam |
| `WAKE_LOCK` | manter a CPU acordada durante o farm 24/7 |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | manter o serviço em primeiro plano com notificação visível |
| `POST_NOTIFICATIONS` | mostrar a notificação do serviço e os alertas de saúde (Android 13+) |
| `RECEIVE_BOOT_COMPLETED` | tentar retomar o serviço após reiniciar o aparelho |

O app não pede localização, contatos, câmera, microfone, armazenamento nem acesso a
arquivos. O Hub portado não adiciona permissões: exportar usa `MediaStore` (sem permissão) e
importar usa o seletor de arquivos do sistema, que entrega apenas o arquivo escolhido.

## Controle do usuário

- Fechar o app / desinstalar remove tudo o que está no aparelho.
- Em Configurações do Android → Apps → Idle Lune → Armazenamento, é possível limpar os dados
  (isso apaga as sessões salvas nas telas).
- O app não integra SDKs de terceiros além do AndroidX WebKit. O código do PokeIdle Hub
  portado roda localmente (veja `THIRD_PARTY_NOTICES.md`).

## Crianças

O app não é direcionado a crianças e não coleta dados de nenhum usuário.

## Contato

Dúvidas de privacidade podem ser abertas como issue no repositório, sem dados pessoais.
