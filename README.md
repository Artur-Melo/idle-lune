# Idle Lune

Gerenciador de telas para jogos idle no Android: mantém várias contas abertas ao mesmo tempo
em WebViews isoladas, com apenas a tela ativa sendo desenhada e as demais continuando o loop
em segundo plano. Pensado para rodar 24/7 em um aparelho dedicado.

> Projeto **não oficial**. Sem relação com PokeIdle I.O, Valor Idle, Idle Verse, Lune Clicker
> ou qualquer outro jogo/marca citada. Veja [Avisos](#avisos-e-limitações).

## Recursos

- **Até 8 telas** simultâneas, cada uma com perfil isolado de WebView (cookies, localStorage e
  IndexedDB separados) quando o WebView do aparelho suporta múltiplos perfis.
- **Catálogo fixo**: PokeIdle I.O, Valor Idle e URL personalizada (somente HTTPS).
- **Modo AFK 24/7 (toggle no menu)**: mantém a tela sempre ligada (`FLAG_KEEP_SCREEN_ON`)
  mesmo sem interação; pode ser ligado/desligado no menu e a escolha fica salva (padrão:
  ligado). Desligado, a tela segue o tempo de bloqueio do aparelho. O brilho da janela segue
  o brilho do aparelho (o app não sobrescreve o brilho nem altera o sistema).
- **Modos de desempenho** (Econômico, Equilibrado e Desempenho): definem o teto de FPS da
  tela ativa (15/30/60 fps), o ritmo das telas em espera (1/2/3 Hz) e o intervalo do pump
  nativo. O modo escolhido fica salvo e aparece na aba Saúde.
- **Vigia automático**: cada tela é monitorada a cada 1 s; travamentos (sem quadros com
  quadros pendentes), timeout de carga (45 s), falhas de rede/HTTP e crash do renderer
  disparam recarga com backoff de 5 s a 120 s. Quando a rede volta, as telas em espera
  tentam na hora.
- **Status e nomes por tela**: cada linha da aba Telas mostra Online, Carregando, Pausada
  ou a falha com contagem para nova tentativa; é possível renomear cada tela (até 24
  caracteres) e pausar/retomar individualmente (a tela pausada não carrega nem roda).
- **Silenciar tudo**: muda o áudio de todas as telas, inclusive a ativa.
- **Alertas de saúde** (toggle no menu): notificações locais para aparelho quente
  (≥ 43,0 °C ou estado térmico severo), carga interrompida (3 checagens na tomada sem
  carregar), tela sem resposta e tela que não carrega após 3 tentativas.
- **PokeIdle Hub embutido (PokeIdle I.O)**: porte do **PokeIdle Hub v1.0.5** de
  joaovitorbogo, autorizado pelo autor (veja [Avisos de terceiros](THIRD_PARTY_NOTICES.md)):
  Auto capturar (intervalo ajustável de 150 a 5000 ms), Auto Hunt, Rotom Sniper com
  **Cockpit** próprio em paisagem e seletor de tela (saldo, anúncios, logs, regras, exportar/
  importar JSON), Potencial, `/rate` e Resgate do Passe (opt-in). Tudo controlado pela nova
  aba **Hub** no menu; dados das contas separados por tela e persistidos no aparelho. Os
  avisos do Sniper aparecem em uma pílula compacta de uma linha no rodapé, sem bloquear
  toques e indicando a tela de origem. O voto automático fica fora desta versão.
- **Serviço de primeiro plano** com wake lock parcial e notificação persistente.
- **Aba Saúde**: temperatura da bateria, estado térmico, nível/carga, FPS da tela ativa e
  tempo online.
- **Sem telemetria, sem anúncios, sem backend.**
- Textos em português (padrão) e inglês.

## Requisitos

- Android 9.0+ (API 28), com Android System WebView atualizado.
- Para compilar do código-fonte: JDK 17 e Android SDK (compileSdk 36). O Gradle vem pelo wrapper.

## Instalação (APK pronto)

1. Baixe o arquivo `idle-lune-v*.apk` mais recente na página de
   [Releases](https://github.com/Artur-Melo/idle-lune/releases).
2. Abra o arquivo no celular e confirme a instalação quando o Android solicitar permissão para
   apps de fontes desconhecidas.
3. Opcionalmente, confira a integridade pelo arquivo `.sha256` anexo na release e pelo
   certificado oficial (`app.idlelune`, SHA-256
   `E0:C6:D8:1E:00:CB:B3:5B:AF:3F:A6:5D:2B:01:76:2E:C0:CE:DB:A5:91:F5:4A:C0:47:B3:F9:6E:C9:2B:5F:AB`).

> O APK publicado usa o pacote `app.idlelune` (instalação limpa). Se você já usa uma versão
> privada anterior com outro `applicationId`, compilar localmente com `-PappId=...` e a sua
> chave anterior preserva os logins existentes.

## Compilar e testar

```bash
./gradlew testDebugUnitTest lint assembleDebug
```

O APK de debug sai em `app/build/outputs/apk/debug/app-debug.apk` e pode ser instalado com:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Build de release e assinatura

O build de release gera um APK **sem assinatura** por padrão. Para assinar, copie
`keystore.properties.example` para `keystore.properties` (ignorado pelo git) e crie sua
própria chave:

```bash
keytool -genkeypair -v -keystore keys/release.keystore -alias release \
  -keyalg RSA -keysize 4096 -validity 10000
```

Nunca versione `keystore.properties`, a keystore ou o APK assinado.

O `applicationId` público é `app.idlelune`. Para gerar um build local que atualize por cima
de uma instalação existente (mantendo os logins salvos), sobrescreva o id sem alterar o
código:

```bash
./gradlew assembleRelease -PappId=seu.id.existente
```

## Como usar

- A **alça flutuante** na borda direita abre e fecha o menu. Ela pode ser arrastada na
  vertical.
- No menu, a aba **Telas** permite escolher a tela ativa, mudar a quantidade de telas
  (1 a 8), trocar o jogo desta tela, aplicar o mesmo jogo em todas (com confirmação),
  recarregar uma ou todas, pausar/retomar uma tela (ícone de pausa) e renomear (ícone de
  lápis ou toque longo na linha). Cada linha mostra o status em tempo real.
- O menu traz ainda os toggles **Silenciar tudo** e **Alertas de saúde** e o seletor
  **Desempenho** (Econômico, Equilibrado ou Desempenho); tudo fica salvo no aparelho.
- Com o **Modo AFK 24/7** ligado (padrão), a tela fica sempre ligada e segue o brilho do
  aparelho; para economizar bateria, reduza o brilho do sistema. Desligue o toggle no menu
  para a tela voltar a apagar pelo tempo de bloqueio do aparelho.
- A aba **Saúde** mostra bateria, temperatura, estado térmico, FPS e tempo online.
- A aba **Hub** liga/desliga o Auto capturar, ajusta o intervalo, o Potencial e o Resgate do
  Passe, mostra o status do Passe por tela e abre o **Cockpit do Rotom Sniper** (em paisagem)
  para escolher qual tela ver/editar e exportar ou importar a configuração em JSON. Auto Hunt
  e o painel "Onde caçar?" aparecem dentro do jogo, ao lado do Pokémon em campo.
- Se uma tela travar, ficar sem rede ou o site falhar, o vigia tenta recarregá-la sozinho
  (com backoff); com os alertas ligados, uma notificação avisa quando o aparelho esquenta,
  a carga para ou uma tela não responde.

## Avisos e limitações

- **Uso não oficial e risco de banimento.** O app injeta um script (veja
  `app/src/main/assets/standby.js`) que mantém as telas "visíveis" e com foco para que os
  jogos não pausem, e nas telas do PokeIdle I.O injeta o bundle do PokeIdle Hub portado
  (`app/src/main/assets/hub/`, créditos e modificações em `THIRD_PARTY_NOTICES.md`). Isso pode
  contrariar os termos de uso dos jogos e resultar em suspensão ou banimento de contas. Use
  por sua conta e risco e prefira contas que você pode perder.
- **Uso 24/7 com carregador** aquece o aparelho e desgasta a bateria. Monitore a aba Saúde,
  use proteção de bateria/limite de carga quando disponível e não deixe o aparelho
  abafado.
- **Reinício do aparelho**: o Android pode bloquear a abertura automática do app após o
  boot (especialmente com criptografia baseada em arquivo). Se isso acontecer, abra o app
  manualmente; telas, URLs e perfis continuam salvos.
- **URL personalizada**: apenas endereços HTTPS. Links para outros domínios e fluxos de
  login de terceiros (ex.: OAuth) abrem no navegador externo, não compartilhando a sessão
  da WebView.
- O texto da interface usa densidade independente (dp) para manter o layout do tema
  consistente mesmo com fonte ampliada no sistema; isso é uma escolha visual e não acompanha
  a escala de fonte de acessibilidade.

## Privacidade

O app não coleta, envia nem vende dados. Não há anúncios, analytics, contas ou servidor
próprio. Veja [docs/PRIVACY.md](docs/PRIVACY.md).

## Documentação

- [Arquitetura](docs/ARCHITECTURE.md)
- [Privacidade](docs/PRIVACY.md)
- [Como contribuir](CONTRIBUTING.md)
- [Segurança](SECURITY.md)
- [Changelog](CHANGELOG.md)
- [Avisos de terceiros](THIRD_PARTY_NOTICES.md)

## Licença

MIT — veja [LICENSE](LICENSE).

---

## English (summary)

Idle Lune is an unofficial Android utility that keeps multiple idle-game accounts open in
isolated WebViews, drawing only the active screen while background screens keep their loop
alive at the pace of the chosen performance mode (15/30/60 fps on the active screen,
1/2/3 Hz on background screens). Features: fixed catalog (PokeIdle I.O, Valor Idle, custom
HTTPS URL), built-in 24/7 mode (AFK toggle keeps the screen on; window brightness follows the
device), a watchdog that reloads stalled or offline screens with exponential backoff
(5 s–120 s), per-screen status, rename and pause/resume, global mute, local health alerts
(heat ≥ 43.0 °C, interrupted charging, unresponsive/failing screens), foreground service with
partial wake lock, and a health tab (battery/temperature/FPS/uptime). No telemetry, ads or
backend. Pre-built signed
APKs (`app.idlelune`) are available on [Releases](https://github.com/Artur-Melo/idle-lune/releases);
building from source requires Android 9.0+ and JDK 17 (`./gradlew testDebugUnitTest lint assembleDebug`).
Not affiliated with any game or brand; automation may violate third-party terms of service
and lead to account bans — use at your own risk. Licensed under MIT.
