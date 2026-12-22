# Política de segurança

## Versões suportadas

| Versão | Suporte |
|--------|---------|
| 1.3.x  | Sim     |
| < 1.3  | Não     |

## Como reportar uma vulnerabilidade

**Não abra uma issue pública.** Use a aba **Security → Report a vulnerability** do GitHub
(GitHub Security Advisories) neste repositório.

Inclua, se possível:

- versão do app e versão do Android/WebView;
- descrição do problema e impacto;
- passos para reproduzir (sem dados de contas reais);
- sugestão de correção, se tiver.

O retorno inicial costuma sair em até 7 dias. Corrigiremos e creditaremos o relato, se você
desejar.

## Escopo

Estão no escopo: o código deste repositório (app Android, script `standby.js`, workflow de
build). Não estão no escopo: vulnerabilidades nos sites de jogos ou no Android/WebView do
aparelho, além de riscos decorrentes do uso do app contra os termos de serviço de terceiros
(veja o README).

## Boas práticas para usuários

- Baixe APKs apenas de fontes em que você confia; este repositório publica o código-fonte,
  não um binário assinado oficialmente.
- Nunca compartilhe sua keystore, `keystore.properties` ou capturas com dados de login.
- Mantenha o Android System WebView atualizado.
