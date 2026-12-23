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

- Baixe APKs apenas pela aba **Releases** oficial deste repositório (confira o arquivo `.sha256`
  e o certificado de assinatura SHA-256
  `E0:C6:D8:1E:00:CB:B3:5B:AF:3F:A6:5D:2B:01:76:2E:C0:CE:DB:A5:91:F5:4A:C0:47:B3:F9:6E:C9:2B:5F:AB`).
- Nunca compartilhe sua keystore, `keystore.properties` ou capturas com dados de login.
- Mantenha o Android System WebView atualizado.
