# Como contribuir

Obrigado pelo interesse! Issues e pull requests são bem-vindos, em português ou inglês.

## Antes de abrir uma issue

- Procure issues existentes para evitar duplicidade.
- **Não publique dados pessoais**: e-mails, IDs de conta, cookies, capturas com dados de
  contas, IPs, seriais ou logs completos de rede. Recorte/mascare capturas de tela.
- Para vulnerabilidades, siga [SECURITY.md](SECURITY.md) em vez de abrir uma issue pública.

## Pull requests

1. Descreva o problema e a solução; mantenha o escopo pequeno.
2. Rode localmente (JDK 17):

   ```bash
   ./gradlew testDebugUnitTest lint assembleDebug
   ```

3. Adicione ou atualize testes unitários para lógica em `Games.java` (ela não depende do
   Android, justamente para ser testável em JVM).
4. Siga o estilo do código existente: Java 17, 4 espaços, sem bibliotecas novas sem
   justificativa (o app tem uma única dependência de runtime).
5. Não inclua keystore, `keystore.properties`, APKs, capturas pessoais ou dados de contas.
6. Atualize `CHANGELOG.md` (seção `Não lançado`) quando a mudança for visível ao usuário.

## Escopo do projeto

O Idle Lune é um gerenciador de telas em WebViews isoladas para jogos idle. Contribuições
para burlar mecanismos de anti-cheat, automatizar cliques/ações dentro dos jogos ou
distribuir conteúdo de terceiros estão fora do escopo.

Ao contribuir, você concorda que sua contribuição será licenciada sob a licença MIT deste
repositório.
