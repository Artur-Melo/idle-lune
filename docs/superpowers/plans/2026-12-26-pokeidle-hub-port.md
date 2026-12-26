# Porte do PokeIdle Hub v1.0.5 para o Idle Lune — Plano de Implementacao

> **Para quem executa:** usar `superpowers:executing-plans` (inline) ou
> `superpowers:subagent-driven-development` (subagentes). Passos usam checkbox (`- [ ]`).
> Commits sao **locais** ao fim de cada tarefa; **proibido** push, tag ou release (D-034).

**Goal:** Embutir o PokeIdle Hub v1.0.5 nas telas do PokeIdle do Idle Lune (Auto Capture/Hunt,
Rotom Sniper, Potencial, `/rate` e Resgate do Passe), com armazenamento central global + por
tela, Cockpit em atividade propria em paisagem e aba "Hub" nativa no drawer, prontos para o
build privado do S20 FE. Voto automatico do IdleHub fica **fora**.

**Architecture:** Scripts adaptados da extensao em `assets/hub/` rodam em document-start via
`addDocumentStartJavaScript` (mundo principal, apenas frame principal), com `hub-shim.js`
traduzindo `chrome.storage/runtime/tabs` para a bridge `WebMessageListener` (`IdleLuneHub`,
origens restritas) com fallback `addJavascriptInterface` + token. O `HubRuntime` (Java) guarda
tudo num `HubStore` JSON (`global` + `panes["0".."7"]`), com `HubPersistence` (tmp+rename,
debounce 250 ms), despacha `onChanged` para telas e Cockpit, e executa `tabs.*`/exportacao.
O Cockpit e uma `CockpitActivity` em paisagem servida por `WebViewAssetLoader` com seletor de
tela; a aba "Hub" do drawer e nativa.

**Tech Stack:** Java 17 (linguagem; sem APIs Java 9+ de biblioteca como `Set.of`/`List.of` —
minSdk 28), Android SDK (compileSdk 36, targetSdk 33, minSdk 28), `androidx.webkit:webkit:1.18.0`,
WebView (`addDocumentStartJavaScript`, `WebMessageListener`, `WebViewAssetLoader`), JUnit 4,
JS da extensao PokeIdle Hub v1.0.5.

**Spec:** `projects/idle-lune/docs/superpowers/specs/2026-12-26-pokeidle-hub-port-design.md`
(visual: `...-design.html`). Ler os dois antes de comecar.

**Fonte da extensao (temp):** `C:\Users\Artur\AppData\Local\Temp\opencode\ext-knoj\src`
(UTF-8; o console do PowerShell corrompe acentos — inspecionar com a tool `read` ou
`[System.IO.File]::ReadAllLines(path, [Text.Encoding]::UTF8)`).

## Restricoes globais

- **Sem dependencias novas** (runtime ou teste). Logica testavel em JVM nao pode usar
  `android.*` nem `org.json` (stubs lancam excecao em teste unitario): usar `HubJson` proprio.
- **Sem APIs de biblioteca Java 9+** (`Set.of`, `List.of`, `Map.of`, `String.isBlank` pode?
  nao — usar `trim().isEmpty()`): Android API 28 nao tem essas classes sem desugaring.
- **Sem voto:** nao portar `voto/jogo.js`, `voto/idlehub.js`, chaves `voto_*`, `background.js`,
  `popup.html/js`, `segundo-plano.js`, `captura-oculta.js`, `loja/`, `icons/`. `voto/passe.js`
  (Resgate do Passe) **entra**.
- **Chaves de storage:** whitelist `enabled`, `intervalMs`, prefixos `rotom_`, `pip_`, `hub_`,
  `passe_`. Por tela: `rotom_player_gold`, `rotom_player_orbs`, `rotom_player_diamonds`,
  `rotom_player_vip`, `rotom_my_listings`, `rotom_sniper_logs`, `passe_ultimo`,
  `passe_proxima`, `passe_status`. Todas as outras permitidas sao globais.
- **Sem publicar nada** no GitHub (D-034). Commits locais em pt-BR sem acento, estilo dos
  commits existentes (ex.: `1.5.0: ...`). `docs/superpowers/` entra em commit local proprio.
- **S20 FE:** build privado `br.com.artur.pokeafk`, `keys/s20fe-private.keystore`,
  `-PappId=br.com.artur.pokeafk`; nunca instalar APK publico por cima; `keystore.properties`
  restaurado para `storeFile=keys/public-release.keystore` no fim (backup em
  `C:\Users\Artur\AppData\Local\Temp\opencode\idlelune-test\keystore.properties.bak`).
- **Agendamento do `alerta-email` intocado**; nada de reboot no aparelho.
- **Gate de build (host):**
  `$env:JAVA_HOME='D:\Android\tools\jdk-17'; $env:GRADLE_USER_HOME='D:\Android\gradle-home'; $env:ANDROID_HOME='D:\Android\sdk'`
  em `projects/idle-lune`, comando `.\gradlew.bat <tarefas>`. `adb.exe` =
  `C:\Users\Artur\AppData\Local\ScrcpyGUI\scrcpy-bin\adb.exe`, serial `RQ8RC07E1PN`.
- **JS:** sem sintaxe que quebre em WebView Chromium atual; manter estilo da extensao;
  `hub-shim.js` e os scripts adaptados vao como assets UTF-8 em `app/src/main/assets/hub/`.
- **Testes:** JVM apenas com JUnit 4. Sempre rodar `testDebugUnitTest lint` e
  `assembleRelease` antes de fechar a entrega.

## Mapa spec -> tarefas

| Spec (secao) | Tarefas |
| --- | --- |
| 2. HubStore/whitelist/escrita atomica/ruleBought | 1, 2 |
| 1. Bridge/protocolo/ACL/fallback | 2, 3, 5 |
| 3. Injecao e assets adaptados | 3, 4, 6 |
| 4. Cockpit + seletor de tela + export/import | 8 |
| 5. Aba "Hub" no drawer | 7 |
| 6. Resgate do Passe | 4, 7 |
| 7. Seguranca e isolamento | 2, 3, 5, 8 |
| 8. Licenca, versao 1.5.0, docs, build privado e validacao | 9, 10 |

---

## Tarefa 1: `HubJson`, `HubStore` e `HubPersistence` (nucleo de dados)

**Files:**
- Create: `app/src/main/java/app/idlelune/HubJson.java`
- Create: `app/src/main/java/app/idlelune/HubStore.java`
- Create: `app/src/main/java/app/idlelune/HubPersistence.java`
- Test: `app/src/test/java/app/idlelune/HubJsonTest.java`
- Test: `app/src/test/java/app/idlelune/HubStoreTest.java`
- Test: `app/src/test/java/app/idlelune/HubPersistenceTest.java`

**Interfaces (pacote `app.idlelune`, classes package-private, `final`):**

```java
final class HubJson {
    static Object parse(String text);              // IllegalArgumentException se invalido
    static String stringify(Object value);         // null -> "null"; Map/List/String/Number/Boolean/null
    static Object copy(Object value);              // copia profunda mutavel (LinkedHashMap/ArrayList)
    static boolean same(Object a, Object b);       // igualdade profunda; numeros comparados por valor
    // parse: objeto -> LinkedHashMap<String,Object>; array -> ArrayList<Object>; inteiro -> Long;
    // fracionario/expoente -> Double; string com escapes JSON; true/false; null.
    // stringify: Long sem ".0"; Double integral (800.0) -> "800"; Double nao finito -> "null".
}

final class HubStore {
    static final int VERSION = 1;
    static final class Change {
        final Object oldValue;   // null se nao existia
        final Object newValue;   // null se removido
        Change(Object oldValue, Object newValue);
        Map<String, Object> toMap(); // {"oldValue": ..., "newValue": ...} (chaves presentes sempre)
    }
    HubStore(Map<String, Object> global, Map<Integer, Map<String, Object>> panes, Runnable onDirty);
    static HubStore empty(Runnable onDirty);
    static HubStore fromJson(String json, Runnable onDirty); // aceita {"version":1,"global":{...},"panes":{"0":{...}}}
    String toJson();                                          // {"version":1,"global":{...},"panes":{"0":{...}}}
    static boolean isAllowedKey(String key);                  // whitelist
    static boolean isPaneKey(String key);                     // 9 chaves por tela
    synchronized Map<String, Object> get(int pane, Object keys);
        // keys: null -> todos (globais + bucket da tela, bucket sobrepoe);
        // String -> {k: v} se presente; List -> so presentes;
        // Map (defaults) -> comeca com defaults e sobrepoe presentes. Copias profundas.
    synchronized Map<String, Object> getPaneOnly(int pane);   // so o bucket da tela
    synchronized Map<String, Object> getGlobal();             // so os globais (copias profundas)
    synchronized Map<String, Object> set(int pane, Map<String, Object> items);
        // roteia por isPaneKey (global x bucket pane); ignora chave fora da whitelist;
        // null = remover chave; normaliza via HubJson.copy; ignora valores iguais (HubJson.same);
        // retorna LinkedHashMap<String, Change> so do que mudou; chama onDirty se mudou.
    synchronized Map<String, Object> setGlobal(Map<String, Object> items);
        // so chaves globais permitidas (ignora chaves de tela); igual ao set para o resto.
    synchronized Map<String, Object> remove(int pane, Object keys, boolean globalAllowed);
        // keys null/String/List/Map(keys). Chave de tela -> bucket `pane`;
        // chave global -> so se globalAllowed; retorna Change(old, null).
        // keys null: pane role remove todas as chaves do bucket; cockpit remove bucket + globais.
    synchronized Map<String, Object> clear(int pane);         // limpa somente o bucket `pane`
    synchronized Map<String, Object> ruleBought(String ruleId, int qty);
        // atomico: le global rotom_sniper_rules (List<Map>), incrementa totalBought (Long) da regra
        // com id canonico == ruleId (numero inteiro vira string sem ".0"), retorna Change da lista.
        // Regra nao achada -> mapa vazio. qty <= 0 -> trata como 1.
}

final class HubPersistence {
    static HubPersistence open(File file);   // cria store vazio se ausente/corrompido (renomeia p/ .bad)
    HubStore store();
    void scheduleSave();                     // debounce 250 ms; coalesce agendamentos
    void flush();                            // grava agora, sincrono (usado em onStop/onDestroy/testes)
    void shutdown();                         // flush + encerra executor daemon
    static void writeAtomic(File target, String data) throws IOException; // tmp + fsync + rename atomico
}
```

**Regras:**
- `onDirty` e chamado **com** a trava do `HubStore` (deve apenas sinalizar barato).
- `HubPersistence.open`: `file` e `filesDir/hub_storage.json`; leitura UTF-8; JSON invalido ou
  versao desconhecida -> move para `hub_storage.json.bad` (se existir) e comeca vazio.
- `writeAtomic`: escreve em `hub_storage.json.tmp` no mesmo diretorio, `getFD().sync()`,
  `Files.move(tmp, target, ATOMIC_MOVE, REPLACE_EXISTING)` com fallback `renameTo`; em falha,
  apaga `.tmp` e propaga `IOException` (o store em memoria continua valido).
- Executor da persistencia: `Executors.newSingleThreadScheduledExecutor` com thread daemon
  `hub-store`; `writeNow` sincronizado com `scheduleSave`/`flush`/`shutdown`.

**Passos (TDD):**

- [ ] 1.1 Escrever `HubJsonTest` cobrindo: parse/stringify de objeto aninhado, array, string
  com escapes/unicode (`\u00e9`, aspas, barra invertida), Long vs Double, `800.0 -> "800"`,
  `same(800L, 800.0)`, `copy` nao compartilha referencias, invalid JSON lanca excecao, texto
  apos o valor (lixo) lanca excecao, nao finito -> `"null"`.
- [ ] 1.2 Rodar `.\gradlew.bat testDebugUnitTest --tests "app.idlelune.HubJsonTest"` e ver falhar
  (classe nao existe).
- [ ] 1.3 Implementar `HubJson` (parser/serializer recursivo simples, sem regex pesada).
- [ ] 1.4 `HubJsonTest` verde.
- [ ] 1.5 Escrever `HubStoreTest`: whitelist (aceita `enabled`, `intervalMs`, `rotom_*`,
  `pip_*`, `hub_*`, `passe_*`; rejeita `foo`, `voto_proxima`, `VOTO_AUTO`); `isPaneKey` para as
  9 chaves e global para `rotom_sniper_rules`, `rotom_market_catalog`, `hub_passe_auto`,
  `passe_proxima` e de tela; `set`/`get` por tela (pane 0 e pane 1 com saldos diferentes,
  `get(pane0, null)` ve globais + ouro da tela 0; defaults em `get`; `get` com lista);
  `set` retorna so chaves alteradas (setar valor igual nao gera Change); broadcast indireto
  (mapa Change); `remove` pelo role tela ignora chave global e chave de outra tela; `remove`
  cockpit com `globalAllowed=true` remove global; `clear` limpa so o bucket; `setGlobal`
  ignora chaves de tela; `ruleBought` incrementa e nao perde incremento com 8 threads x 50
  chamadas (total 400) e retorna `rotom_sniper_rules` atualizado; `toJson`/`fromJson`
  round-trip; `onDirty` chamado so quando ha mudanca.
- [ ] 1.6 Rodar `HubStoreTest` e ver falhar; implementar `HubStore`; teste verde.
- [ ] 1.7 Escrever `HubPersistenceTest` (usar `TemporaryFolder` do JUnit ou `File.createTempFile`
  em `target/tmp`): `open` em arquivo inexistente cria store vazio; `set` + `flush` grava JSON
  valido; reabrir le os mesmos dados; JSON corrompido -> store vazio + `.bad` criado; apos
  `flush` nao existe `.tmp`; `shutdown` persiste pendencia.
- [ ] 1.8 Implementar `HubPersistence`; testes verdes; rodar
  `.\gradlew.bat testDebugUnitTest --tests "app.idlelune.Hub*"`.
- [ ] 1.9 Commit local: `1.5.0: HubStore com buckets global/por tela, whitelist e persistencia atomica`
  (incluir tambem os dois arquivos de design em `docs/superpowers/specs/` e este plano no
  primeiro commit do porte).

---

## Tarefa 2: `HubProtocol` (roteamento das ops + ACL por papel)

**Files:**
- Create: `app/src/main/java/app/idlelune/HubProtocol.java`
- Test: `app/src/test/java/app/idlelune/HubProtocolTest.java`

**Interfaces:**

```java
final class HubProtocol {
    enum Role { PANE, COCKPIT }
    static final class Broadcast {
        final Integer pane;                       // null = mudanca global; int = bucket da tela
        final LinkedHashMap<String, Object> changes; // {"chave": {"oldValue": ..., "newValue": ...}}
    }
    static final class Outcome {
        final String replyJson;                   // sempre JSON {"id","ok","result"|"error"}
        final List<Broadcast> broadcasts;         // ordem: global(null) antes do bucket
        final boolean changed;
    }
    interface Host {
        Map<String, Object> runtimeMessage(Role role, int pane, Map<String, Object> message);
        List<Map<String, Object>> tabsQuery();
        boolean tabsSendMessage(int tabId, Map<String, Object> message);
        String saveTextFile(String filename, String content); // caminho salvo ou null em falha
    }
    static Outcome handle(HubStore store, Role role, int pane, String rawRequest, Host host);
}
```

**Protocolo (JSON):** requisicao `{id, op, ...}`; id string ou numero (qualquer outro/missing
-> `null` no reply). Reply `{id, ok:true, result}` ou `{id, ok:false, error}` (nunca lanca
excecao para fora: JSON invalido/nao-objeto -> `bad_json`; requisicao > 4 MB -> `too_large`;
op ausente -> `bad_request`; op desconhecido -> `unknown_op`).

**Bucket da tela (`pane`):** no papel `PANE` o indice e sempre o da WebView (o campo `pane`
da requisicao e ignorado). No papel `COCKPIT`, o campo `pane` da requisicao (inteiro 0..255;
default = parametro `pane` de `handle`, 0) escolhe o bucket usado por `storage.get/set/remove/
clear`; `pane` invalido (nao inteiro/fora 0..255) -> `bad_request`. O shim do Cockpit injeta
`pane: selectedPane` em toda requisicao. Broadcasts de chaves de bucket saem com
`Broadcast.pane = <bucket>` (para o Cockpit filtrar pelo `selectedPane`).

| `op` | Campos | Papeis | Resultado |
| --- | --- | --- | --- |
| `storage.get` | `keys` opcional (ausente/null= tudo; string; array; objeto defaults) | ambos | objeto mesclado global + bucket `pane` (padrao do `HubStore.get`) |
| `storage.set` | `items` objeto (obrigatorio) | ambos | `{}`; changes via broadcast (globais `pane=null`, tela `pane=pane`) |
| `storage.remove` | `keys` (null = tudo; string/array/objeto) | ambos | `{}`; bucket para chaves de tela; globais so no COCKPIT (`globalAllowed=true`) |
| `storage.clear` | — | ambos | `{}`; limpa somente o bucket `pane` |
| `runtime.sendMessage` | `message` objeto; so `action:"OPEN_COCKPIT"` e aceita | ambos | resposta do `Host.runtimeMessage`; outra acao -> `unsupported_action` |
| `tabs.query` | `query` ignorado (sempre todas as telas) | COCKPIT (PANE -> `forbidden`) | array do `Host.tabsQuery` (`[{id,url,active,title}]`) |
| `tabs.sendMessage` | `tabId` inteiro, `message` objeto | COCKPIT (PANE -> `forbidden`) | `{ok:true}`; `Host.tabsSendMessage` false -> `tab_not_found`; tabId invalido -> `bad_request` |
| `sniper.ruleBought` | `ruleId` string/numero, `qty` opcional 1..1000 (default 1) | ambos | `{changed: bool}`; broadcast global `rotom_sniper_rules` quando mudou; qty fora -> `bad_request` |
| `cockpit.saveTextFile` | `filename` string, `content` string (<= 4 MB) | COCKPIT (PANE -> `forbidden`) | `{path}`; `Host.saveTextFile` null -> `save_failed`; filename higienizado |
| `cockpit.setPane` | `pane` inteiro 0..255 | COCKPIT (PANE -> `forbidden`) | `{pane}` (echo; estado do seletor fica no shim) |
| `ping` | — | ambos | `{role:"pane"\|"cockpit", pane, version:1}` |
| `chess`/outra | — | — | `unknown_op` |

**Detalhes:**
- `storage.set`/`remove`/`clear`: `HubStore` devolve `Map<String, Change>`; separar chaves
  `isPaneKey` (broadcast `pane=pane`) das globais (broadcast `pane=null`), convertendo cada
  `Change` com `toMap()`. Sem mudancas -> `broadcasts` vazio.
- `sniper.ruleBought`: `ruleId` numerico vira string canonica (inteiro sem `.0`) antes de
  chamar `store.ruleBought`; `qty` ausente = 1; `qty` nao inteiro/<=0/>1000 -> `bad_request`.
- `saveTextFile`: higienizar `filename` = ultimo segmento apos `/` ou `\`, caracteres fora de
  `[A-Za-z0-9._-]` viram `_`, limite 80 chars, vazio -> `config.json`, sem extensao -> `.json`.
  `content` maior que 4 MB -> `too_large`.
- `runtime.sendMessage` `OPEN_COCKPIT`: no `Host` real e no-op que devolve
  `Collections.singletonMap("ok", true)` (o botao que abre o Cockpit e nativo da aba Hub;
  `popup.js` nao e portado). Aceito nos dois papeis (acao conhecida).
- `Outcome.replyJson` montado com `HubJson.stringify` num `LinkedHashMap` (`id`, `ok`,
  `result`/`error`).
- `handle(store, role, pane, raw, host)`: para `COCKPIT`, resolve o bucket pelo campo `pane`
  da requisicao (ver acima) e usa esse valor em todas as ops de storage e nos broadcasts;
  `ping` devolve `pane` resolvido. Para `PANE`, ignora o campo.

**Passos (TDD):**
- [ ] 2.1 Escrever `HubProtocolTest` com um `Host` fake em memoria cobrindo: `ping` pane e
  cockpit; `storage.get` mesclado por tela (pane 0 gold=10, pane 1 gold=99; pane 0 ve 10,
  cockpit com `pane:1` no campo da requisicao ve 99; globais visiveis nos dois; COCKPIT com
  `pane` invalido -> `bad_request` e PANE ignora o campo `pane` da requisicao); `storage.set` de chave de tela gera
  broadcast `pane=0` com `oldValue/newValue` e de chave global gera `pane=null`; `set` misto
  gera 2 broadcasts na ordem global, tela; `storage.remove` de pane ignora chave global
  (`enabled` continua), cockpit remove global; `storage.clear` nao apaga globais; whitelist
  (chave `foo`/`voto_proxima` ignorada: sem change, sem broadcast); `tabs.query` e
  `tabs.sendMessage` proibidos para PANE (`forbidden`) e permitidos para COCKPIT (tabId
  invalido -> `bad_request`, host false -> `tab_not_found`); `runtime.sendMessage` aceita
  `OPEN_COCKPIT` e rejeita `OUTRA` (`unsupported_action`); `sniper.ruleBought` com ruleId
  numerico como string, qty default 1, qty invalido, regra inexistente (`changed:false`, sem
  broadcast); `cockpit.saveTextFile` proibido para PANE, higieniza `../../a b.json` ->
  `a_b.json`, sem extensao ganha `.json`, host null -> `save_failed`; `cockpit.setPane` so
  cockpit; JSON invalido -> `bad_json` com `id:null`; op desconhecida -> `unknown_op`; id
  numerico e string preservados; requisicao > 4 MB -> `too_large`.
- [ ] 2.2 Rodar `.\gradlew.bat testDebugUnitTest --tests "app.idlelune.HubProtocolTest"` e
  ver falhar; implementar `HubProtocol`; teste verde.
- [ ] 2.3 Commit local: `1.5.0: protocolo da bridge do Hub com ACL por papel e broadcasts`.

---

## Tarefa 3: `hub-shim.js` e `HubBundle` (montagem do bundle de injecao)

**Files:**
- Create: `app/src/main/assets/hub/hub-shim.js`
- Create: `app/src/main/java/app/idlelune/HubBundle.java`
- Test: `app/src/test/java/app/idlelune/HubBundleTest.java`

**Contrato do `hub-shim.js` (primeiro script do bundle; roda no frame principal):**

- Transporte:
  - `window.__ilHubRole` = `'pane'` ou `'cockpit'` (definido no bundle / no HTML antes do shim).
  - Se `window.IdleLuneHub && typeof window.IdleLuneHub.postMessage === 'function'` ->
    transporte `'webmessage'`: envia `IdleLuneHub.postMessage(JSON.stringify(req))`; respostas
    chegam por `window.__ilHub.receiveReply(jsonString)` (chamado pelo Java via
    `evaluateJavascript` no frame principal da WebView).
  - Senao, se `window.IdleLuneHubFallback && typeof window.IdleLuneHubFallback.post === 'function'`
    e o bundle injetou `window.__ilHubToken` (string; apagado do window apos o shim ler para
    variavel de closure): transporte `'jsinterface'`, chamada **sincrona**
    `IdleLuneHubFallback.post(token, JSON.stringify(req))` que devolve o JSON de reply.
  - Nenhum dos dois: `console.error('[IdleLune Hub] bridge ausente')` e APIs respondem vazio.
  - `window.__ilHubShim = { ready: true, transport: <'webmessage'|'jsinterface'|'none'>, role }`.
- `window.__ilHub`:
  - `req(op, payload)` -> Promise (resolve `result`; em erro resolve `null` e
    `console.warn`; nunca rejeita). Cada requisicao recebe `id` incremental numerico e, no
    papel `'cockpit'`, `pane: selectedPane` (o Java usa esse campo como bucket). Sempre inclui
    `op` e copia os campos de `payload` (objeto).
  - `receiveReply(jsonString)`: faz parse, resolve o promise pendente pelo `id`.
  - `dispatchRaw(jsonString)`: parse do envelope `{type:"storage", pane:<int|null>, changes:{...}}`.
    Se `role === 'cockpit'` e `pane !== null` e `pane !== selectedPane` -> **ignora**. Caso
    contrario chama `dispatchStorage(changes)`.
  - `dispatchStorage(changes)`: chama cada listener de `chrome.storage.onChanged` com
    `(changes, 'local')` dentro de try/catch.
  - `dispatchRuntimeMessage(message)`: chama listeners de `runtime.onMessage` com
    `(message, sender, sendResponse)`; `sender = {id:'idle-lune-hub', tab: selectedPane, url: ''}`;
    captura `sendResponse` sincrono; retorna o primeiro valor definido (ou `null`). E usado
    pelo Java via `dispatchRawRuntimeMessage(jsonString)` (parse + chamada; retorna valor).
  - `selectedPane` (cockpit; default 0), `setPane(i)`: atualiza `selectedPane` e chama
    callbacks de `onPaneChanged(fn)` (usado pelo `hub-cockpit.js`).
  - `every(ms, fn)` (repetidor, primeira chamada apos `ms`), `after(ms, fn)` (uma vez),
    `cancel(id)`: agendador baseado em `requestAnimationFrame` + `performance.now()` (o pump
    do standby alimenta rAF). Um unico ticker rAF ativo enquanto houver tarefas; excecao em
    `fn` e logada e nao mata o ticker; `ms` minimo 1. Expor tambem como `window.__ilHubEvery`,
    `window.__ilHubAfter`, `window.__ilHubCancel` (atalhos globais).
- `chrome` (anexar em `window.chrome` existente, sem apagar outras propriedades):
  - `chrome.storage.local`:
    - `get(keys, cb)`: op `storage.get` (`keys` ausente/null -> sem campo `keys`; string/array
      vao direto; objeto vai como `defaults`). Resolve `result || {}`; se `cb` chamar `cb(res)`.
      Sempre retorna Promise (codigo da extensao usa callback e `await`).
    - `set(items, cb)`: op `storage.set` `{items}`; `cb()`; Promise resolve `undefined`.
    - `remove(keys, cb)`: op `storage.remove` `{keys}`; `cb()`.
    - `clear(cb)`: op `storage.clear`; `cb()`.
  - `chrome.storage.onChanged = { addListener(fn), removeListener(fn), hasListener(fn) }`.
  - `chrome.runtime = chrome.runtime || {}` com: `id = 'idle-lune-hub'`, `lastError`
    indefinido (nao definir ou deixar `undefined`), `sendMessage(message, cb)` (op
    `runtime.sendMessage` `{message}`; devolve `result`), `onMessage` com
    `addListener/removeListener/hasListener`. **Nao expor `getURL`.**
  - `chrome.tabs = { query(query, cb), sendMessage(tabId, message, cb) }` -> ops `tabs.query`
    (`{query}`) e `tabs.sendMessage` (`{tabId, message}`). No papel `pane` as ops sao
    recusadas pelo Java (`forbidden` -> resolve `null`).
  - Respostas de erro: `null` (e, se houver `cb`, chamar `cb(null)`), nunca excecao.
- `window.__ilHub.op = window.__ilHub.req` (usado pelo `hub-boot.js` para `sniper.ruleBought`).

**Interfaces `HubBundle`:**

```java
final class HubBundle {
    static final String ORIGIN_RULE = "https://pokeidle.io";
    static final String ORIGIN_RULE_WILDCARD = "https://*.pokeidle.io";
    /** Monta o bundle completo do bundle de injecao das telas (puro, testavel em JVM). */
    static String assemble(String css, List<String> coreScripts, List<String> idleScripts,
                           String fallbackTokenOrNull);
    /** Le os assets/hub/* uma vez e devolve o bundle base (sem token), cacheado. */
    static String baseBundle(android.content.Context ctx);
    /** Bundle com token do fallback (quando a WebView usa addJavascriptInterface). */
    static String paneBundle(android.content.Context ctx, String fallbackTokenOrNull);
}
```

**Ordem em `assemble`:** guarda de frame principal -> IIFE -> `window.__ilHubRole='pane'` ->
(se token: `window.__ilHubToken='<token>'`) -> shim -> `<style>` com o CSS concatenado ->
cada `coreScripts[i]` embrulhado em `;(function(){ ... })();` -> cada `idleScripts[i]`
embrulhado em `;(function(){ __ilReady(function(){ ... }); })();` -> fecha IIFE.
- Guarda de frame principal: `var __ilMain=false; try{__ilMain=(window.top===window);}catch(e){} if (__ilMain) { ... }`.
- `__ilReady(fn)`: se `document.readyState === 'loading'` usa
  `DOMContentLoaded` `{once:true}`, senao executa ja; try/catch loga
  `console.error('[IdleLune Hub]', e)`.
- CSS vira `(function(){var s=document.createElement('style'); s.textContent = <string JSON>; (document.head||document.documentElement).appendChild(s);})();`
  (string JSON via `HubJson.stringify(css)`).
- Assets lidos por `baseBundle` (via `ctx.getAssets().open("hub/" + nome)`): `hub-shim.js`
  (fora do embrulho, primeiro script), depois os scripts da Tarefa 4 na ordem definida la;
  CSS da Tarefa 4. `baseBundle` cacheia `static volatile String`.
- Se `fallbackTokenOrNull` nao for null, injeta `window.__ilHubToken='<token>'` (token so
  `[a-f0-9]`).

**Passos (TDD):**
- [ ] 3.1 Escrever `HubBundleTest`: `assemble` com scripts/CSS falsos verifica a ordem
  (role -> token -> shim -> style -> core -> idle), embrulho IIFE e `__ilReady` nos idle, CSS
  escapado como string JSON valida, guarda `window.top === window` presente, `fallbackToken`
  ausente quando null; `assemble` nao contem `chrome.runtime.getURL` (falso positivo: usar
  fixture sem getURL); verificar que o bundle nao fecha o IIFE antes dos scripts.
- [ ] 3.2 Implementar `HubBundle`; teste verde.
- [ ] 3.3 Escrever `hub-shim.js` completo conforme o contrato (comentario de cabecalho citando
  o porte autorizado e origem do shim). Sem `getURL`.
- [ ] 3.4 Verificar sintaxe: `node --check app/src/main/assets/hub/hub-shim.js` se `node`
  existir no host; senao, revisao manual + teste no aparelho (Tarefa 10).
- [ ] 3.5 Commit local: `1.5.0: hub-shim (chrome.storage/runtime/tabs) e montagem do bundle`.

---

## Tarefa 4: assets adaptados da extensao (`app/src/main/assets/hub/`)

**Files (todos em `app/src/main/assets/hub/`, UTF-8):**

| Asset novo | Origem em `ext-knoj/src` | Adaptacao |
| --- | --- | --- |
| `hook.js` | `auto-capture/src/hook.js` | copia exata (so nota de porte no topo) |
| `game.js` | `auto-capture/src/game.js` | copia exata |
| `ritmo.js` | `auto-capture/src/ritmo.js` | copia exata (gerado; nao editar logica) |
| `engine.js` | `auto-capture/src/engine.js` | copia exata |
| `geo.js` | `auto-capture/src/geo.js` | copia exata |
| `ui.js` | `auto-capture/src/ui.js` | copia exata (o `setInterval(posicionarBotao, 1500)` e de UI, mantem nativo) |
| `auto.js` | `auto-capture/src/auto.js` | `setInterval(avaliar, AVALIAR_A_CADA_MS)` (linha ~400) -> `__ilHubEvery(AVALIAR_A_CADA_MS, avaliar)`; os tres `setTimeout(avaliar, 300)` (linhas ~290, ~511, ~524) -> `__ilHubAfter(300, avaliar)`; resto (inclusive `alarmeTrava` curto) igual |
| `items_db.js` | `items_db.js` (raiz) | copia exata (compartilhado com o Cockpit) |
| `injected.js` | `injected.js` | **remover linhas 7–35** (bloco anti-inatividade: `document.hidden`, `visibilityState`, `hasFocus`, bloqueio de eventos, `navigator.locks`, audio silencioso) — o `standby.js` cuida disso; trocar o `setInterval(() => { ... }, 3000)` da varredura do Sniper (abre na linha ~1457, fecha em `}, 3000);` linha ~1497) por `__ilHubEvery(3000, () => { ... });` mantendo o corpo; demais `setInterval` (4500/1500/2000/700 ms: HUD/mercado) ficam nativos; nota de porte no topo |
| `capture.js` | `auto-capture/content.js` | `agendar()`: `clearTimeout(timer)`/`setTimeout(..., atraso)` -> `__ilHubCancel(timer)`/`timer = __ilHubAfter(atraso, () => { clicarProximo(); agendar(); })`; limpeza de slots 30 s (`setInterval`) -> `__ilHubEvery(30000, ...)`; `setInterval(acoplar, 1500)` -> `__ilHubEvery(1500, acoplar)`; `requestAnimationFrame(acoplar)` mantem; resto igual (checkbox do jogo grava `enabled` global via shim; `pihCaptura/pihIntervalo` em `dataset` mantidos) |
| `potencial.js` | `potencial/content.js` | inicio/parada dinamicos por `hub_potencial` (detalhado abaixo) |
| `rate.js` | `rate/rate.js` | remover o bloco de auto-injecao `if (typeof chrome !== 'undefined' && chrome.runtime && chrome.runtime.getURL ...)` (linhas 4–12); manter `window.__rateInjetadoNativamente = true;` e todo o resto; `setInterval(injetarBotao, 400)` fica nativo |
| `mercado.js` | `rate/mercado.js` | remover o bloco de auto-injecao (linhas 4–10); manter `window.__rateMercadoInjetadoNativamente = true;`; `setInterval(injetarBotaoMercado, 400)` fica nativo |
| `passe.js` | `voto/passe.js` | `setTimeout(tick, 6000)` -> `__ilHubAfter(6000, tick)`; `setInterval(tick, TICK_MS)` -> `__ilHubEvery(TICK_MS, tick)`; resto igual (chaves `hub_passe_auto` global, `passe_proxima`/`passe_ultimo` por tela via shim) |
| `ui.css` | `auto-capture/src/ui.css` | copia exata |
| `potencial.css` | `potencial/content.css` | copia exata |
| `rate.css` | `rate/rate.css` | copia exata |
| `hub-boot.js` | derivado de `content_script.js` | reescrito sem inject (detalhado abaixo) |
| `NOTICE.txt` | novo | credito/atribuicao (texto na Tarefa 9) |

**Nao copiar:** `segundo-plano.js`, `captura-oculta.js`, `voto/jogo.js`, `voto/idlehub.js`,
`background.js`, `popup.html`, `popup.js`, `manifest.json`, `loja/`, `icons/` (dois icones
`icons/ouro.png` e `icons/orbe.png` citados no `cockpit.js` nao existem: o handler de erro do
Cockpit esconde a imagem apos o fallback; aceito).

**Ordem no bundle (`HubBundle.baseBundle`):**
- core (document-start): `hook.js`, `game.js`, `ritmo.js`, `engine.js`, `geo.js`, `ui.js`,
  `auto.js`, `items_db.js`, `injected.js`, `hub-boot.js`.
- idle (DOM-ready): `capture.js`, `potencial.js`, `rate.js`, `mercado.js`, `passe.js`.
- CSS: `ui.css` + `potencial.css` + `rate.css` (nessa ordem, concatenados com `\n`).
- Todos os scripts entram embrulhados em IIFE pelo `HubBundle` (nao embrulhar manualmente).

**`hub-boot.js` (detalhe):**
- IIFE; mantem `isExtensionContextValid()`, `safeStorageGet`, `safeStorageSet`.
- Ao carregar: `chrome.storage.local.get(['rotom_sniper_rules','rotom_sniper_config','rotom_sniper_enabled'], cb)`
  e posta `{source:'ROTOM_POPUP', type:'INIT_SNIPER', enabled (default true), rules (default []), globalConfig (defaults originais das linhas 65–81 do content_script.js)}` via `window.postMessage(..., '*')`.
- `handleWindowMessage` igual ao original (filtro `event.source === window && data.source === 'ROTOM_SNIPER'`), **exceto**
  `SNIPER_BOUGHT`: nao faz get/set de regras; chama
  `window.__ilHub && window.__ilHub.op('sniper.ruleBought', { ruleId: String(ruleId), qty: qty || 1 })`
  (o broadcast de `rotom_sniper_rules` volta como `onChanged` -> `UPDATE_SNIPER_RULES`).
  Demais tipos (`SNIPER_LOG`, `BALANCE_UPDATE`, `VIP_STATUS_UPDATE`, `MY_LISTINGS_UPDATE`,
  `MARKET_CATALOG_UPDATE`, `RMT_CATALOG`, `ITEMS_NAMES` merge, `ITEMS_CATALOG` merge,
  `ITEM_OFFERS_UPDATE`) identicos ao original.
- `chrome.storage.onChanged.addListener`: identico (reposta `SET_SNIPER_ENABLED`,
  `UPDATE_SNIPER_RULES`, `UPDATE_SNIPER_CONFIG` para `window`).
- `chrome.runtime.onMessage.addListener`: identico (acoes `SET_SNIPER_ENABLED`,
  `UPDATE_SNIPER_RULES`, `UPDATE_SNIPER_CONFIG`, `CLEAR_SNIPER_LOGS`, `FETCH_MY_LISTINGS`,
  `CANCEL_MARKET_OFFER`, `FETCH_COMMUNITY_CATALOG`, `FETCH_ITEM_OFFERS`, `BUY_MANUAL_OFFER`,
  `CREATE_MARKET_LISTING`; `sendResponse({ok:true})` sincrono; `return true`).
- Cabecalho com nota de porte e origem (`content_script.js` v1.4.3).

**`potencial.js` (detalhe):**
- Envolver o corpo original em `iniciarPotencial()` / `pararPotencial()`; estado top-level:
  `let ativo=false, observer=null, barra=null, varrerTimer=null, salvarTimer=null` (mover
  `barra` para esse escopo se hoje for local de `garantirBarra`).
- `iniciarPotencial()`: se `ativo` retorna; `ativo=true`; `falhou.clear()`; le
  `chrome.storage.local.get([CHAVE_CACHE, CHAVE_X, 'hub_potencial'], r => {...})`: se
  `r.hub_potencial === false` -> `ativo=false; return;`; restaura `cache`/`X`; guarda
  `observer = new MutationObserver(...)` e observa `document.body`; chama `varrer()`.
- `pararPotencial()`: `ativo=false`; `observer?.disconnect(); observer=null;`;
  `clearTimeout(varrerTimer); clearTimeout(salvarTimer);`; `barra?.remove(); barra=null;`;
  `document.querySelectorAll('.pip-pot').forEach(el => el.remove())`; `rodando=false; movendo=false;`
  `confirmando=null; pausadoAte=0;`.
- Guardar `if (!ativo) return;` no inicio de `varrer`, `processarFila`, `salvarCache` e
  `garantirBarra`; o callback de `varrer` tambem checa `ativo`.
- Listener `pointerdown` fica top-level (registrado uma vez).
- No fim (top-level):
  `chrome.storage.local.get({ hub_potencial: true }, r => { if (r.hub_potencial !== false) iniciarPotencial(); });`
  e `chrome.storage.onChanged.addListener(ch => { if (!ch.hub_potencial) return; if (ch.hub_potencial.newValue === false) pararPotencial(); else iniciarPotencial(); });`.
- Aceite: desligar `hub_potencial` remove selos `.pip-pot` e a barra `.pip-barra` e para
  observer/loops sem recarregar a tela; religar restaura cache e volta a calcular.

**Passos:**
- [ ] 4.1 Copiar os assets com PowerShell (`Copy-Item`, Encoding preservado) e aplicar as
  adaptacoes com a tool `edit` (uma por arquivo). Adicionar nota de porte no topo dos arquivos
  alterados: `// Porte Idle Lune (PokeIdle Hub v1.0.5, autor joaovitorbogo, porte autorizado em 26/12/2026).`
- [ ] 4.2 Concluir `hub-boot.js` e `potencial.js`.
- [ ] 4.3 Verificar por grep em `assets/hub`: nenhum `getURL`, nenhum `navigator.locks`,
  nenhum `rotom-keepalive`, nenhum `defineProperty(document, 'hidden'`, nenhum `voto_` em
  logica (so texto permitido), `injected.js` com `__ilHubEvery(3000`, `passe.js` com
  `__ilHubEvery(TICK_MS, tick)` e `__ilHubAfter(6000, tick)`, `auto.js` com
  `__ilHubEvery(AVALIAR_A_CADA_MS, avaliar)`, `capture.js` sem `setInterval`/`setTimeout`
  restantes fora de `dorme`.
- [ ] 4.4 `node --check` em cada `.js` novo/adaptado se `node` existir; senao revisao manual
  (pareneses/IIFE) + teste no aparelho.
- [ ] 4.5 Commit local: `1.5.0: assets do PokeIdle Hub adaptados para injecao nas telas`.

---

## Tarefa 5: `HubJs` e `HubRuntime` (bridge Android, broadcasts, Host)

**Files:**
- Create: `app/src/main/java/app/idlelune/HubJs.java`
- Test: `app/src/test/java/app/idlelune/HubJsTest.java`
- Create: `app/src/main/java/app/idlelune/HubRuntime.java`

**Interfaces:**

```java
final class HubJs {
    /** Literal JS string (aspas duplas) seguro: escapa \\, ", \n, \r, \t, controles < 0x20,
     *  U+2028 e U+2029. Usado para embutir JSON em evaluateJavascript. */
    static String stringLiteral(String s);
}

final class HubRuntime {
    interface FileSaver { String saveTextFile(String filename, String content); } // caminho ou null
    enum BridgeKind { WEB_MESSAGE, JS_INTERFACE, NONE }

    static synchronized HubRuntime get(Context ctx);   // singleton com applicationContext
    HubStore store();
    HubPersistence persistence();
    boolean isWebMessageSupported();                   // WebViewFeature.WEB_MESSAGE_LISTENER
    BridgeKind paneBridgeKind();                       // para validacao
    String fallbackToken(int paneIndex);               // token do fallback da tela ou null (webmessage)
    String cockpitFallbackToken();                     // token do fallback do Cockpit ou null (webmessage)

    void attachPane(WebView wv, int index, String url, String name);
    void updatePane(int index, String url, String name, boolean active);
    void setActivePane(int index);
    void setPaneName(int index, String name);
    void removePane(int index);                        // remove registro + removeJavascriptInterface
    void detachAllPanes();
    void attachCockpit(WebView wv);
    void detachCockpit(WebView wv);
    void setFileSaver(FileSaver saver);
    void clearFileSaver(FileSaver saver);              // so limpa se ainda for o mesmo

    void setGlobal(Map<String, Object> items);         // aba Hub: store.setGlobal + broadcast + notify
    void resetPasseProxima(int panes);                 // set(i,{passe_proxima:0}) p/ i<panes + broadcasts
    void setChangeListener(Runnable listener);         // MainActivity (chamado na thread principal)
    void flush();                                      // persistence.flush()
}
```

**Comportamento:**
- **Construcao:** `HubPersistence.open(new File(ctx.getFilesDir(), "hub_storage.json"))`;
  `mainHandler = new Handler(Looper.getMainLooper())`. Tudo que chama `evaluateJavascript` passa
  por `runOnMain` (executa direto se ja estiver na main thread; senao `mainHandler.post`).
- **`attachPane`:** registra `PaneEntry{index, wv, url, name, active}` e a bridge:
  - `WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)`:
    `WebViewCompat.addWebMessageListener(wv, "IdleLuneHub", Collections.singleton("https://pokeidle.io"), listener)`.
    Listener (`role=PANE`, indice da entry): aceita so `message.getType() == WebMessageCompat.TYPE_STRING`;
    rejeita `!isMainFrame` (retorna sem responder); valida `sourceOrigin` (`https` + host
    `pokeidle.io` + porta padrao); chama `HubProtocol.handle(store, Role.PANE, index, data, host)`;
    `replyProxy.postMessage(out.replyJson)`; depois `broadcast(out)`. Excecoes: `Log.w("IdleLuneHub", ..., e)`.
  - Fallback (feature ausente ou `addWebMessageListener` lancar): gera token 32 hex com
    `SecureRandom`; `wv.addJavascriptInterface(new FallbackBridge(index, token), "IdleLuneHubFallback")`;
    guarda token em `fallbackTokens` (por indice) e `paneBridgeKind = JS_INTERFACE`.
    `FallbackBridge.post(String token, String json)` (`@JavascriptInterface`): confere token
    (comparacao em tempo constante; senao devolve `{"id":null,"ok":false,"error":"forbidden"}`),
    chama `HubProtocol.handle` (roda na thread JavaBridge — `HubStore` e snapshots sao
    sincronizados), devolve `replyJson` sincronamente e faz `broadcast(out)` (que posta para a
    main thread). `tabs.sendMessage`/entregas tambem via `runOnMain`.
  - `paneBridgeKind()`: `WEB_MESSAGE` se a ultima `attachPane` usou listener; `JS_INTERFACE`
    se fallback; `NONE` se nenhuma tela PokeIdle anexada.
- **`attachCockpit`:** listener igual, `role=COCKPIT`, origem `https://appassets.androidplatform.net`,
  indice default 0 (o bucket vem do campo `pane` da requisicao — Tarefa 2). Guarda
  `cockpitView`; `detachCockpit` limpa se for a mesma. Fallback para cockpit: mesmo esquema
  (token proprio; o HTML do Cockpit nao injeta token — o fallback do Cockpit so e usado se
  `paneBundle`-equivalente; ver abaixo).
  - **Fallback do Cockpit:** `attachCockpit` usa o mesmo esquema com chave `-1`
    (`cockpitToken`). Para o token chegar antes do `hub-shim.js` sem asset dinamico:
    `cockpit.html` inclui `<script src="hub-token.js"></script>` antes de `hub-shim.js`, e
    o `WebViewClient` do `CockpitActivity` intercepta
    `https://appassets.androidplatform.net/assets/hub/hub-token.js` devolvendo
    `window.__ilHubToken=<HubJs.stringLiteral(token) ou "null">;` (o token e lido de
    `hubRuntime.cockpitFallbackToken()`, ou `null` no caminho WebMessage; o shim apaga
    `window.__ilHubToken` apos ler na closure).
- **Host (`RuntimeHost`):**
  - `runtimeMessage(role, pane, msg)`: `OPEN_COCKPIT` -> `{ok:true}` (no-op; o Cockpit abre
    pelo botao nativo da aba Hub).
  - `tabsQuery()`: lista snapshot das entries com WebView (ordenado por indice):
    `{id: Integer, url, active: Boolean, title: name}`.
  - `tabsSendMessage(tabId, msg)`: acha a entry `tabId`; se nao existir -> `false`; envia via
    `evaluateJavascript` no WebView da tela:
    `(function(){try{if(!window.__ilHub||typeof window.__ilHub.dispatchRawRuntimeMessage!=='function')return null;return window.__ilHub.dispatchRawRuntimeMessage(<HubJs.stringLiteral(HubJson.stringify(msg))>);}catch(e){return null;}})()`
    e retorna `true` (entrega fire-and-forget; `hub-boot` responde `{ok:true}`).
  - `saveTextFile(name, content)`: delega ao `FileSaver` atual (CockpitActivity); sem saver
    ou excecao -> `null`.
- **`broadcast(Outcome out)`:** para cada `Broadcast`: envelope
  `{"type":"storage","pane":<int|null>,"changes":{...}}` via `HubJson.stringify`; script
  `window.__ilHub&&window.__ilHub.dispatchRaw(<HubJs.stringLiteral(envelope)>)`;
  alvos: `pane == null` -> todas as WebViews de tela + cockpit; `pane == i` -> WebView da tela
  i (se anexada) + cockpit. Sempre via `runOnMain`; falhas ignoradas. Se houve broadcast (ou
  mudanca via aba Hub) chama `changeListener` na main thread (para a aba Hub atualizar o
  status do Passe).
- **`removePane`:** remove entry do mapa, `wv.removeJavascriptInterface("IdleLuneHubFallback")`
  e limpa token do indice (o bucket no `HubStore` permanece). `detachAllPanes` limpa todos.
- **`setGlobal` / `resetPasseProxima`:** usam `store.setGlobal` / `store.set(i, {"passe_proxima": 0L})`,
  montam `Broadcast` (global `pane=null`; por tela `pane=i`), chamam `broadcast`/notify.
- **`flush`:** `persistence.flush()`. O singleton nao e encerrado enquanto o processo viver.

**Passos (TDD para `HubJs`):**
- [ ] 5.1 `HubJsTest`: aspas, barras, quebras de linha, controle `\u0001`, U+2028/U+2029
  escapados, string vazia -> `""`, JSON embutido continua valido para `HubJson.parse` quando
  desescapado. Implementar `HubJs`; verde.
- [ ] 5.2 Implementar `HubRuntime` conforme acima (imports: `android.webkit.*`,
  `androidx.webkit.*`, `android.net.Uri`, `android.os.*`, `android.content.Context`,
  `android.util.Log`; sem `Set.of`/`Map.of`).
- [ ] 5.3 Compilar: `.\gradlew.bat compileDebugJavaWithJavac` (falha esperada so se houver
  erro de tipo/import; `HubRuntime` ainda nao e usado por ninguem).
- [ ] 5.4 Commit local: `1.5.0: HubRuntime com bridge WebMessageListener, fallback com token e broadcasts`.

---

## Tarefa 6: integracao no `MainActivity` (injecao + registro das telas)

**Files:**
- Modify: `app/src/main/java/app/idlelune/MainActivity.java`
- Modify: `app/src/main/assets/hub/` (nenhum; `installHubScripts` le do `HubBundle`)

**Mudancas (pontos exatos do arquivo atual, 2108 linhas):**
1. **Campos** (perto de `installedOriginRules`, linha ~158):
   - `private HubRuntime hubRuntime;`
   - `private final Map<WebView, Set<String>> installedHubOrigins = new HashMap<>();`
   - `private final Handler hubUiHandler = new Handler(Looper.getMainLooper());`
   - `private boolean hubUiRefreshPending = false;`
   - `private final Runnable hubUiRefresh = () -> { hubUiRefreshPending = false; if (isDrawerOpen() && drawerTab == TAB_HUB) rebuildDrawer(); };`
2. **`onCreate`** (linha ~182, depois de `documentStartSupported = ...` e antes de
   `ensurePanes(panes)`): `hubRuntime = HubRuntime.get(this); hubRuntime.setChangeListener(() -> { if (hubUiRefreshPending) return; hubUiRefreshPending = true; hubUiHandler.postDelayed(hubUiRefresh, 400); });`
3. **`ensurePanes`** (linhas 1124–1172):
   - ao remover WebView excedente (linha ~1138): `installedHubOrigins.remove(wv); if (hubRuntime != null) hubRuntime.removePane(idx);`
   - ao criar WebView nova (linha ~1154): `if (hubRuntime != null) hubRuntime.attachPane(wv, idx, retryUrl(idx), displayName(idx));`
4. **`loadPane`** (linha 1463): depois de `installStandbyScript(wv, target);` (linha 1482):
   - `installHubScripts(wv, target);`
   - `syncHubPane(idx);`
5. **`isPokeIdleHost(String url)`** (novo helper): `Uri.parse` seguro; host igual a
   `pokeidle.io` ou terminando em `.pokeidle.io` (case-insensitive) e scheme `https` ou `http`.
6. **`installHubScripts(WebView wv, String paneUrl)`** (novo, ao lado de `installStandbyScript`):
   - `if (!documentStartSupported || wv == null || hubRuntime == null || !isPokeIdleHost(paneUrl)) return;`
   - regras fixas `HUB_RULES = {HubBundle.ORIGIN_RULE, HubBundle.ORIGIN_RULE_WILDCARD}` (Set
     imutavel estatico criado com `HashSet`+`unmodifiableSet`); controle por WebView em
     `installedHubOrigins` (mesmo padrao de `installedOriginRules`: so registra o que falta;
     como o conjunto e sempre o mesmo, registra uma vez por WebView);
   - `int idx = webViews.indexOf(wv); String token = idx >= 0 ? hubRuntime.fallbackToken(idx) : null;`
     (o token do fallback e por indice de tela; `null` no caminho `WebMessageListener`);
   - `String bundle = HubBundle.paneBundle(this, token);`
   - `WebViewCompat.addDocumentStartJavaScript(wv, bundle, Collections.unmodifiableSet(missing));`
     em try/catch (`Log.e("IdleLune", "Falha ao injetar Hub", e)`); em caso de falha **nao**
     marcar como instalado (permite tentar de novo no proximo load). O bundle e grande (~350 KB):
     se o aparelho recusar/limitar, dividir `HubBundle` em core+idle (dois
     `addDocumentStartJavaScript` na ordem) — decidir na Tarefa 10.
7. **`showPane`** (linha 1256): depois de `shownIndex = index; activeIndex = index; ...`:
   `if (hubRuntime != null) hubRuntime.setActivePane(index);`
8. **`syncHubPane(int idx)`** (novo helper): `if (hubRuntime == null || idx < 0) return; hubRuntime.updatePane(idx, idx < paneUrls.size() ? paneUrls.get(idx) : Games.URL_DEFAULT, displayName(idx), idx == activeIndex);`
   Chamar tambem: no dialogo de renomear (depois de atualizar `paneStates.get(idx).name`,
   linha ~398: `syncHubPane(idx);`) e em `applyCustomUrl`/onde `paneUrls.set(activeIndex, canonical)`
   (linha ~1400: `syncHubPane(activeIndex);`).
9. **`recoverWebView`** (linha 2016): apos `webViews.remove(idx);` -> `installedHubOrigins.remove(old); if (hubRuntime != null) hubRuntime.removePane(idx);`; apos criar `fresh` e adicionar em `webViews` ->
   `if (hubRuntime != null) hubRuntime.attachPane(fresh, idx, retryUrl(idx), displayName(idx));`
   (se a tela estiver na tela, `setActivePane(idx)` nao e necessario: `activeIndex` continua idx).
   O `loadPane` seguinte registra o bundle na nova WebView.
10. **`onStop`** (linha 1877): no inicio `if (hubRuntime != null) hubRuntime.flush();`.
11. **`onDestroy`** (linha 1894): antes de destruir as WebViews:
    `if (hubRuntime != null) { hubRuntime.setChangeListener(null); hubRuntime.detachAllPanes(); hubRuntime.flush(); }`
    e `hubUiHandler.removeCallbacks(hubUiRefresh); installedHubOrigins.clear();`.
12. **`buildToggleRow`** e `Ui` continuam iguais (a aba Hub usa esses helpers na Tarefa 7).

**Observacoes:**
- `installStandbyScript` (standby) continua separado e registrado antes do Hub; nao alterar
  `standby.js` nesta tarefa.
- O bundle do Hub so e registrado para telas PokeIdle; Valor Idle/URL custom nao recebem
  nenhum script do Hub (standby continua para todas as origens permitidas).
- Nada de `evaluateJavascript` novo no `MainActivity` (o `HubRuntime` cuida).

**Passos:**
- [ ] 6.1 Aplicar as mudancas 1–11 com `edit` (uma por bloco, preservando estilo).
- [ ] 6.2 `.\gradlew.bat compileDebugJavaWithJavac` verde.
- [ ] 6.3 Rodar `.\gradlew.bat testDebugUnitTest` (suite atual + novos testes) verde.
- [ ] 6.4 Commit local: `1.5.0: injecao do bundle do Hub e registro das telas no MainActivity`.

---

## Tarefa 7: aba "Hub" no drawer (nativa) + strings pt/en

**Files:**
- Modify: `app/src/main/java/app/idlelune/MainActivity.java`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/values-en/strings.xml`

**Mudancas no `MainActivity`:**
1. Constante `private static final int TAB_HUB = 2;` ao lado de `TAB_HEALTH` (linha ~78).
2. `rebuildDrawer` (linhas 560–712):
   - abas: `for (int t = 0; t < 3; t++)`; texto `tabTitle(t)` (helper: `t == 0 ? R.string.tab_screens : t == 1 ? R.string.tab_health : R.string.tab_hub`); manter altura `dp(38)`/peso 1; se "Telas/Saúde/Hub" ficar apertado em 300dp, reduzir a fonte para 12.5f.
   - conteudo: `if (drawerTab == TAB_HEALTH) { ... alert toggle + healthView ... } else if (drawerTab == TAB_HUB) { buildHubTab(content); } else { buildScreensTab(content); }`
   - `setDrawerOpen(true)` continua resetando para `TAB_SCREENS` (comportamento existente; nao mudar).
3. Novo `private void buildHubTab(LinearLayout content)`:
   - `HubStore store = hubRuntime.store(); Map<String,Object> g = store.getGlobal();`
   - leitura tipada com defaults: `enabled` = Boolean falso; `intervalMs` = Number 800 (clamp 150..5000); `hub_potencial` = Boolean true; `hub_passe_auto` = Boolean false. Helpers `boolVal(g, key, def)`, `longVal(g, key, def)` (Number.longValue()).
   - **credito:** TextView `R.string.hub_credit` (9.5sp, `Ui.LABEL`, padding top 10dp).
   - **Auto capturar:** `buildToggleRow(R.string.hub_auto_capture_title, sub_on, sub_off, desc_on, desc_off, enabled, () -> { hubRuntime.setGlobal(Collections.singletonMap("enabled", !enabled)); rebuildDrawer(); })` (topMargin 8dp). Textos com `getString`; `buildToggleRow` atual recebe strings (sem mudar a assinatura).
   - **Intervalo:** `buildHubIntervalRow(long ms)` (novo): linha no estilo card (`Ui.solid(this, 0x0CFFFFFF, 13f, 1f, 0x16FFFFFF)`, padding 12/8, minHeight 56dp) com textos a esquerda (titulo `hub_interval_title`, subtitulo `getString(R.string.hub_interval_value, ms)` verde/`Ui.GREEN_FG` e `hub_interval_desc` 9.5sp TEXT2) e dois botoes circulares/clickable a direita: `−` (contentDescription `hub_desc_dec`) e `+` (`hub_desc_inc`), 44dp de alvo (usar `Ui.clickable` + `Ui.solid`/`Ui.ripple`, `Ui.text` 20f); clique: `long next = clamp(ms + delta, 150, 5000)` com passo 50 (arredondar ms para multiplo de 50 antes); se mudou: `hubRuntime.setGlobal(Collections.singletonMap("intervalMs", next)); rebuildDrawer();`.
   - **Potencial:** toggle `hub_potencial` idem (default true): `setGlobal(Collections.singletonMap("hub_potencial", !potencial)); rebuildDrawer();`.
   - **Resgate do Passe:** toggle `hub_passe_auto` (default false): ao ligar (`!passeOn`): `hubRuntime.setGlobal(Collections.singletonMap("hub_passe_auto", true)); hubRuntime.resetPasseProxima(panes);` ao desligar: `setGlobal(... false)`; `rebuildDrawer()`.
   - **Status do Passe por tela:** card com titulo `hub_passe_status_title` (11sp TITLE bold) e, para `i = 0..panes-1`: `Map<String,Object> p = store.getPaneOnly(i)`; montar linha:
     - `passe_ultimo`: Map com `quando` (Number millis) e `texto` (String); `passe_proxima`: Number millis.
     - data `new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date(millis))`.
     - detalhes: se sem `passe_ultimo` e sem `passe_proxima` futuro -> `hub_passe_none`; senao juntar `hub_passe_last` (se ultimo) e `hub_passe_next` (se proxima > agora) com `" · "`.
     - linha TextView 10.5sp `Ui.TEXT2`: `displayName(i) + ": " + detalhes` (nome em `Ui.TITLE`? usar SpannableString ou duas TextViews; simples: TextView unica com nome em negrito via `SpannableStringBuilder`/`StyleSpan(Typeface.BOLD)`).
   - **Botao Cockpit:** `TextView` estilizado (`Ui.clickable` + `Ui.gradient(this, new int[]{0xFF5B8CFF, 0xFF7C5CFF}, LEFT_RIGHT, 13f, 0, 0)` + `Ui.ripple`, texto branco 13.5f bold, altura min 48dp, `R.string.hub_open_cockpit`); onClick: `setDrawerOpen(false); startActivity(new Intent(MainActivity.this, CockpitActivity.class));` (try/catch ActivityNotFoundException -> Toast). `HubChrome`/file saver nao mudam.
   - **Dica:** TextView `R.string.hub_hint` 10sp `Ui.TEXT2`, padding 10/6.
   - O refresh ao vivo do status do Passe vem do `changeListener` da Tarefa 6 (rebuildDrawer com throttle de 400 ms quando a aba Hub esta aberta); nada extra.
4. **Strings** (`values/strings.xml` pt-BR com acentos + `values-en/strings.xml` paridade exata de chaves):
   - `tab_hub` = "Hub" / "Hub"
   - `hub_credit` = "PokeIdle Hub v1.0.5 — automações de joaovitorbogo, porte autorizado pelo autor." / "PokeIdle Hub v1.0.5 — automations by joaovitorbogo, port authorized by the author."
   - `hub_auto_capture_title` = "Auto capturar" / "Auto capture"
   - `hub_auto_capture_sub_on` = "Clicando nos Pokémon caídos" / "Clicking fallen Pokémon"
   - `hub_auto_capture_sub_off` = "Desligado" / "Off"
   - `hub_auto_capture_desc_on` / `_off` = "Auto capturar ligado" / "Auto capturar desligado" (EN equivalentes)
   - `hub_interval_title` = "Intervalo do Auto capturar" / "Auto capture interval"
   - `hub_interval_value` = "%1$d ms" / "%1$d ms"
   - `hub_interval_desc` = "Entre 150 e 5000 ms, passo de 50 ms." / "Between 150 and 5000 ms, 50 ms steps."
   - `hub_desc_dec` = "Diminuir intervalo" / "Decrease interval"; `hub_desc_inc` = "Aumentar intervalo" / "Increase interval"
   - `hub_potencial_title` = "Potencial" / "Potential"
   - `hub_potencial_sub_on` = "Calculando a evolução final na coleção" / "Computing final evolution in the collection"
   - `hub_potencial_sub_off` = "Desligado" / "Off"
   - `hub_potencial_desc_on` / `_off`
   - `hub_passe_title` = "Resgate do Passe" / "Pass redemption"
   - `hub_passe_sub_on` = "Resgata prêmios quando o jogo liberar" / "Redeems rewards when the game allows"
   - `hub_passe_sub_off` = "Desligado" / "Off"
   - `hub_passe_desc_on` / `_off`
   - `hub_passe_status_title` = "Status do Passe por tela" / "Pass status per screen"
   - `hub_passe_none` = "sem registro" / "no record"
   - `hub_passe_last` = "último: %1$s — %2$s" / "last: %1$s — %2$s"
   - `hub_passe_next` = "próximo: %1$s" / "next: %1$s"
   - `hub_open_cockpit` = "Abrir Cockpit do Rotom Sniper" / "Open Rotom Sniper Cockpit"
   - `hub_hint` = "Auto Hunt e o painel \"Onde caçar?\" ficam dentro do jogo, ao lado do Pokémon em campo." / "Auto Hunt and the \"Where to hunt?\" panel live inside the game, next to the active Pokémon."
   - `cockpit_title` = "Cockpit do Rotom Sniper" / "Rotom Sniper Cockpit"
   - `cockpit_back` = "Voltar" / "Back"
   - `cockpit_saved` = "Exportado para %1$s" / "Exported to %1$s"
   - `cockpit_save_failed` = "Não foi possível exportar o arquivo" / "Could not export the file"
   - `cockpit_js_ok`, `cockpit_js_cancel` = "OK"/"Cancelar" e "OK"/"Cancel"
   - Conferir paridade: `values` e `values-en` com o mesmo conjunto de chaves (script PowerShell de comparacao).

**Passos:**
- [ ] 7.1 Editar `MainActivity.rebuildDrawer` + criar `buildHubTab`/`buildHubIntervalRow`/helpers (`tabTitle`, `boolVal`, `longVal`, `formatMillis`).
- [ ] 7.2 Adicionar strings nos dois idiomas; checar paridade de chaves.
- [ ] 7.3 `buildHubTab` referencia `CockpitActivity.class` (Tarefa 8): executar 7.1/7.2 e
  emendar a Tarefa 8 antes do primeiro build; compilar com
  `.\gradlew.bat compileDebugJavaWithJavac lintDebug` ao fim da Tarefa 8.
- [ ] 7.4 Commit local (junto com a Tarefa 8 ou separado): `1.5.0: aba Hub no drawer com Auto capturar, intervalo, Potencial, Passe e status por tela`.

---

## Tarefa 8: Cockpit (`CockpitActivity`, assets do Cockpit, seletor de tela, manifest)

**Files:**
- Create: `app/src/main/java/app/idlelune/CockpitActivity.java`
- Create: `app/src/main/assets/hub/cockpit.html` (copia de `ext-knoj/src/cockpit.html`)
- Create: `app/src/main/assets/hub/cockpit.js` (copia adaptada de `ext-knoj/src/cockpit.js`)
- Create: `app/src/main/assets/hub/hub-cockpit.js` (novo)
- (`items_db.js` e `hub-shim.js` ja existem em `assets/hub/`)
- Modify: `app/src/main/AndroidManifest.xml`

**Adaptacoes em `cockpit.js` (minimas, com nota de porte no topo):**
1. **Bug de VIP:** na carga inicial (linha ~1038) trocar
   `if (result.rotom_player_vip !== undefined) { isPlayerVip = true; updateSlotsDisplay(); }`
   por `if (result.rotom_player_vip !== undefined) { isPlayerVip = Boolean(result.rotom_player_vip); updateSlotsDisplay(); }`;
   no `storage.onChanged` (linha ~1108) trocar `isPlayerVip = true;` por
   `isPlayerVip = Boolean(changes.rotom_player_vip.newValue);`.
2. **Exportar JSON:** no clique de `btn-export-cfg` (linhas 1197–1212), depois de montar `data`:
   `const nome = 'rotom-sniper-config-' + new Date().toISOString().slice(0, 10) + '.json';`
   `if (window.__ilHub && typeof window.__ilHub.saveTextFile === 'function') { window.__ilHub.saveTextFile(nome, JSON.stringify(data, null, 2)); return; }`
   (manter o fallback blob/anchor para navegador; `window.__ilHub.saveTextFile` e definido no
   shim no papel cockpit: chama `req('cockpit.saveTextFile', {filename, content})` e retorna o
   path).
3. **CLEAR_SNIPER_LOGS por tela:** em `sendToActiveTab` (linha ~867), apos o bloco
   `chrome.storage.local.set(...)` (linhas 869–879), inserir
   `if (message.action === 'CLEAR_SNIPER_LOGS') return;` — o `storage.set` do cockpit grava so
   no bucket da tela selecionada; sem o broadcast, as outras telas nao perdem os logs delas.
4. Resto identico (inclusive `chrome.storage.local.remove` se houver, agora roteado pelo
   protocolo com o campo `pane`).

**`cockpit.html`:** antes de `<script src="items_db.js"></script>` (linha 2141) inserir:
```html
  <script src="hub-token.js"></script>
  <script>window.__ilHubRole = 'cockpit';</script>
  <script src="hub-shim.js"></script>
```
e depois de `<script src="cockpit.js"></script>` inserir
`<script src="hub-cockpit.js"></script>`. Nao mudar mais nada no HTML (CSS inline fica).

**`hub-cockpit.js` (novo, roda depois do `cockpit.js`):**
- IIFE; registra `DOMContentLoaded` (executa depois do listener do `cockpit.js`).
- Constante `PANE_KEYS = ['rotom_player_gold','rotom_player_orbs','rotom_player_diamonds','rotom_player_vip','rotom_my_listings','rotom_sniper_logs','passe_ultimo','passe_proxima','passe_status']`.
- Cria `<select id="il-pane-select" class="btn">` com estilo inline escuro (fundo `#0f1a2e`, cor `#dbe7ff`, borda `1px solid rgba(143,178,255,.45)`, altura 24px, fonte 10px, margem esquerda 8px, max-width 180px) e insere em `.brand-group` (antes do botao Exportar, ou apos `brand-title`).
- `async function carregar()`: `const tabs = await chrome.tabs.query({}) || [];` preenche opcoes `value=t.id`, texto `Tela ${t.id + 1} · ${t.title || ('Tela ' + (t.id + 1))}`; escolhe `active` ou 0; `sel.value = idx; __ilHub.setPane(idx); atualizarDados();`
- `function atualizarDados()`: `chrome.storage.local.get(null, (res) => { const changes = {}; PANE_KEYS.forEach(k => { changes[k] = { oldValue: undefined, newValue: res ? res[k] : undefined }; }); __ilHub.dispatchStorage(changes); });` (o shim do Cockpit usa o `selectedPane` novo no `get(null)`; os handlers de `onChanged` do `cockpit.js` atualizam saldo, VIP, logs e anuncios).
- `sel.addEventListener('change', ...)`: `__ilHub.setPane(Number(sel.value)); atualizarDados();`.
- Opcional: atualizar `sel` quando `tabs` mudarem (nao ha evento; recarrega a lista ao abrir o Cockpit, suficiente).
- Nao mexe em regras/toggles globais; `cockpit.js` ja cuida.

**`CockpitActivity.java` (pacote `app.idlelune`, `extends Activity`):**
- Imersiva como `MainActivity.applyImmersive()` (replicar o padrao existente; adicionar
  `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES` em API 28+ se o padrao do projeto permitir).
- Layout programatico: `LinearLayout` vertical, fundo `0xFF070B14`; barra superior
  horizontal 44dp (`0xFF0B1020`, padding 8dp): botao voltar `Ui.clickable(this,
  getString(R.string.cockpit_back), 13f, Ui.CLOSE_FG, true, Ui.ripple(Ui.solid(this,
  Ui.CLOSE_BG, 11f, 1f, Ui.CLOSE_STROKE)), 40)` + `setOnClickListener(v -> finish())`;
  titulo `R.string.cockpit_title` (14f, `Ui.TITLE`, bold, peso 1, marginLeft 10dp).
- `WebView`: settings de endurecimento iguais ao `createWebView` do `MainActivity`
  (`JS on`, `DOM storage on`, `database on`, `mediaPlaybackRequiresUserGesture(false)`,
  `cache LOAD_DEFAULT`, mixed content NEVER, `allowFileAccess(false)`,
  `allowContentAccess(true)` para o `<input type=file>` de importar JSON,
  `allowFileAccessFromFileURLs(false)`, `allowUniversalAccessFromFileURLs(false)`,
  `javaScriptCanOpenWindowsAutomatically(false)`, `supportMultipleWindows(false)`,
  `safeBrowsingEnabled(true)`, `setSupportZoom(true)`, `setBuiltInZoomControls(true)`,
  `setDisplayZoomControls(false)`, `setUseWideViewPort(true)`, `setLoadWithOverviewMode(true)`;
  `setBackgroundColor(Color.BLACK)`; sem `addJavascriptInterface` fora do fallback do runtime).
- `WebViewAssetLoader` com `AssetsPathHandler(this)` em `/assets/`;
  `WebViewClient`:
  - `shouldInterceptRequest`: se host `appassets.androidplatform.net` e path
    `/assets/hub/hub-token.js` -> `WebResourceResponse("application/javascript", "utf-8", ByteArrayInputStream(("window.__ilHubToken=" + (token == null ? "null" : HubJs.stringLiteral(token)) + ";").getBytes(UTF_8)))`;
    senao, se host `appassets.androidplatform.net` -> `assetLoader.shouldInterceptRequest(uri)`;
    senao `null` (rede normal para sprites/imagens do PokeIdle).
  - `shouldOverrideUrlLoading`: host `appassets.androidplatform.net` -> `false`; outros ->
    `Intent.ACTION_VIEW` (try/catch) e `true`.
  - `onConsoleMessage`: `Log.i("IdleLuneHub", "cockpit: " + message.message() + " @ " + message.sourceId() + ":" + message.lineNumber() + " [" + message.messageLevel() + "]"); return true;`
  - `onRenderProcessGone`: `finish(); return true;` (nao derruba o app).
- `WebChromeClient`:
  - `onJsAlert` -> `AlertDialog.Builder(this).setMessage(message).setPositiveButton(android.R.string.ok, (d, w) -> result.confirm()).setOnCancelListener(d -> result.cancel()).show(); return true;` (se `isFinishing()` -> `result.cancel(); return true;`).
  - `onJsConfirm` -> botoes OK (`result.confirm()`) / Cancelar (`result.cancel()`), `setOnCancelListener` cancel; return true.
  - `onJsPrompt` -> `EditText` com `defaultValue`, botoes OK (`result.confirm(ed.getText().toString())`) / Cancelar; return true.
  - `onShowFileChooser(wv, callback, params)`: se `fileChooserCallback != null` chamar `cancel()`; guarda; `Intent.ACTION_GET_CONTENT` + `CATEGORY_OPENABLE` + `setType("*/*")` + `EXTRA_MIME_TYPES {"application/json","text/plain"}`; `startActivityForResult(intent, REQ_FILE)` (REQ_FILE=2001); return true.
  - `onActivityResult`: se `REQ_FILE` e `fileChooserCallback != null`: `Uri[] out = (data != null && data.getData() != null) ? new Uri[]{data.getData()} : null; fileChooserCallback.onReceiveValue(out); fileChooserCallback = null;` (senao `super`).
- Bridge: antes de `loadUrl`: `hubRuntime = HubRuntime.get(this); hubRuntime.attachCockpit(webView); hubRuntime.setFileSaver(fileSaver);` e
  `webView.loadUrl("https://appassets.androidplatform.net/assets/hub/cockpit.html");`
- `fileSaver` (campo `HubRuntime.FileSaver`):
  - API 29+: `MediaStore.Downloads` (`DISPLAY_NAME`, `MIME_TYPE "application/json"`, `RELATIVE_PATH Environment.DIRECTORY_DOWNLOADS + "/IdleLune"`, `IS_PENDING=1`; `insert`; escreve bytes UTF-8 em `openOutputStream`; `update` com `IS_PENDING=0`); caminho devolvido `"Download/IdleLune/" + filename`.
  - API 28: `new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "IdleLune")` (`mkdirs`), escreve arquivo, devolve caminho absoluto.
  - Falha: log + Toast `R.string.cockpit_save_failed` (via `runOnUiThread`/Handler) + retorna `null`. Sucesso: Toast `getString(R.string.cockpit_saved, path)`.
- `onDestroy`: `hubRuntime.clearFileSaver(fileSaver); hubRuntime.detachCockpit(webView);` cancelar `fileChooserCallback` se pendente; remover/destruir WebView; `super.onDestroy()`.
- **Manifest:** dentro de `<application>`:
  ```xml
  <activity
      android:name=".CockpitActivity"
      android:exported="false"
      android:screenOrientation="sensorLandscape"
      android:configChanges="orientation|screenSize|smallestScreenSize|screenLayout|keyboard|keyboardHidden|navigation|uiMode|density|fontScale"
      android:label="@string/cockpit_title"
      android:theme="@style/Theme.IdleLune"
      android:windowSoftInputMode="adjustResize" />
  ```
- **Nota de layout:** o Cockpit foi feito para desktop 1160x760; apos o primeiro teste no S20 FE,
  ajustar zoom inicial (`setInitialScale`/`setLoadWithOverviewMode`) ou CSS em `hub-cockpit.js`
  (ex.: `zoom` no `body`) para caber em paisagem, sem esconder botoes.

**Passos:**
- [ ] 8.1 Copiar `cockpit.html` e `cockpit.js` para `assets/hub/`; aplicar as 3 adaptacoes
  no `cockpit.js`; editar o HTML; criar `hub-cockpit.js`.
- [ ] 8.2 Criar `CockpitActivity.java` e registrar no manifest.
- [ ] 8.3 `.\gradlew.bat compileDebugJavaWithJavac lintDebug` verde; se o lint reclamar de
  orientacao/`setJavaScriptEnabled` (ja suprimido no padrao do projeto), seguir o mesmo padrao
  de anotacoes do `MainActivity`.
- [ ] 8.4 Commit local: `1.5.0: Cockpit do Rotom Sniper em atividade propria com seletor de tela`.

---

## Tarefa 9: versao 1.5.0, licenca/creditos e documentacao

**Files:**
- Modify: `app/build.gradle` (`versionCode 9`, `versionName '1.5.0'`)
- Modify: `THIRD_PARTY_NOTICES.md`
- Create: `app/src/main/assets/hub/NOTICE.txt`
- Modify: `CHANGELOG.md`
- Modify: `README.md`
- Modify: `docs/ARCHITECTURE.md`
- Modify: `docs/PRIVACY.md`
- Modify: `..\..\DECISIONS.md` (D-037), `..\..\TASKS.md` (item 3.14), `..\..\HANDOFF.md`

**Conteudo:**
- **`THIRD_PARTY_NOTICES.md`:** nova secao `## PokeIdle Hub (porte embutido)`:
  PokeIdle Hub v1.0.5 (extensao Chrome `knojfddobegkclaiiikgbihdbbagdaoc`, autor
  **joaovitorbogo**); porte/adaptacao embutido no Idle Lune autorizado pelo autor em
  26/12/2026 (conforme informado pelo usuario); arquivos derivados em
  `app/src/main/assets/hub/` (`hook.js`, `game.js`, `ritmo.js`, `engine.js`, `geo.js`,
  `ui.js`, `auto.js`, `items_db.js`, `injected.js`, `capture.js`, `potencial.js`, `rate.js`,
  `mercado.js`, `passe.js`, `hub-boot.js`, `ui.css`, `potencial.css`, `rate.css`,
  `cockpit.html`, `cockpit.js`); modificacoes feitas no porte; licenca original nao declarada
  explicitamente — codigo de terceiros com credito mantido e uso restrito ao que foi
  autorizado; `hub-shim.js`, `hub-cockpit.js`, `HubStore`/`HubProtocol`/`HubRuntime`/
  `HubBundle`/`CockpitActivity` sao codigo proprio do Idle Lune (MIT). Voto automatico
  (`voto/jogo.js`, `voto/idlehub.js`), `background.js`, `popup.*`, `loja/` e icones nao
  foram portados.
- **`assets/hub/NOTICE.txt`:** resumo curto em pt-BR com o mesmo conteudo (versao, autor,
  data da autorizacao, lista de arquivos derivados, modificacoes, ausencia de voto).
- **`CHANGELOG.md`:** entrada `## 1.5.0 — 2026-12-26` (pt-BR, estilo das anteriores): porte
  do PokeIdle Hub v1.0.5 com credito ao autor; Auto Capture/Hunt, Rotom Sniper (Cockpit
  proprio em paisagem + seletor de tela), Potencial, `/rate`, Resgate do Passe (opt-in);
  armazenamento `hub_storage.json` global + por tela; aba "Hub" no drawer; voto automatico
  fora; dados existentes preservados; build privado S20 FE (sem publicacao).
- **`README.md`:** na lista de recursos, mencionar o Hub embutido e o credito ao autor com
  link para `THIRD_PARTY_NOTICES.md`; manter texto existente.
- **`docs/ARCHITECTURE.md`:** secao "Hub (PokeIdle Hub portado)": `HubStore`/`HubPersistence`
  (`filesDir/hub_storage.json`, `global` + `panes[0..7]`, whitelist, escrita atomica
  debounced 250 ms, flush em onStop/onDestroy), `HubProtocol` (ops + ACL pane x cockpit),
  `HubRuntime` (WebMessageListener restrito a `https://pokeidle.io` e
  `https://appassets.androidplatform.net`, `!isMainFrame` rejeitado, fallback
  `addJavascriptInterface` + token, broadcasts `onChanged` com envelope `{type:"storage",
  pane, changes}`), `HubBundle` (bundle unico em document-start, ordem core/idle/CSS, guarda
  de frame principal, loops criticos via `__ilHubEvery`), `CockpitActivity` +
  `WebViewAssetLoader` + `hub-token.js` + export/import, aba Hub nativa, chaves por tela x
  globais, `standby.js` inalterado.
- **`docs/PRIVACY.md`:** sem novas permissoes; `hub_storage.json` fica no armazenamento
  privado do app; exportacao de configuracao vai para `Download/IdleLune` somente por acao
  explicita do usuario; nada e enviado a servidores do Idle Lune; `idlehub.io`/voto nao sao
  acessados; imagens/sprites continuam vindo de `pokeidle.io` dentro do jogo.
- **`DECISIONS.md`:** adicionar **D-037** (26/12/2026): porte do PokeIdle Hub v1.0.5
  autorizado pelo autor (via usuario) e executado dentro do Idle Lune; voto automatico fora
  nesta fase; dados da conta por tela, toggles/regras/catalogos globais; credito/atribuicao
  obrigatorios; build privado primeiro; publicacao (push/tag/release) exige nova liberacao
  explicita (D-034).
- **`TASKS.md`:** atualizar o item 3.14 (porte) para concluido no S20 FE (sem marcar
  publicacao/release); anotar validacao. **`HANDOFF.md`:** resumo de 26/12 com o estado da
  v1.5.0 (build privado, versao 1.5.0/code 9, nao publicado, keystore restaurado, validacao).
- **Paridade de strings pt/en** conferida na Tarefa 7 e `THIRD_PARTY_NOTICES.md` sem acentos
  corrompidos (arquivo UTF-8; usar a tool `write`/`edit`).

**Passos:**
- [ ] 9.1 Atualizar versao no `build.gradle`.
- [ ] 9.2 Criar/atualizar os textos acima (usar a tool `read` antes de editar cada doc).
- [ ] 9.3 `git status` para garantir que nenhum segredo (`keystore.properties` privado,
  `keys/`, `hub_storage.json`) entrou no commit.
- [ ] 9.4 Commit local: `1.5.0: documentacao, avisos de terceiros e decisao D-037`.

---

## Tarefa 10: build privado, validacao no S20 FE e fechamento

**Files (fora do repo, em temp):**
- `C:\Users\Artur\AppData\Local\Temp\opencode\idlelune-test\rel150\idle-lune-v1.5.0-s20fe.apk`
- backup/restauracao de `keystore.properties`

**Build privado:**
- [ ] 10.1 Em `projects/idle-lune`: `git status` limpo; confirmar backup do
  `keystore.properties` publico em `...\idlelune-test\keystore.properties.bak` e copiar de novo
  se preciso.
- [ ] 10.2 **APK de validacao:** definir temporariamente `WEBVIEW_DEBUG = true` no
  `MainActivity` (como nas fases anteriores, para CDP via `adb forward`), apontar
  `keystore.properties` para `keys/s20fe-private.keystore` (copiar o arquivo privado
  `keys/s20fe-private.properties` para `keystore.properties`, se tiver o mesmo formato
  `storeFile=...`; senao preencher `storeFile=keys/s20fe-private.keystore` + credenciais do
  arquivo privado) e rodar:
  `.\gradlew.bat testDebugUnitTest lint assembleRelease -PappId=br.com.artur.pokeafk`.
- [ ] 10.3 Verificar o APK: `apksigner verify --print-certs` (certificado privado do S20 FE) e
  `aapt2 dump badging` (`package: name='br.com.artur.pokeafk' versionCode='9' versionName='1.5.0'`).
- [ ] 10.4 Instalar com `adb -s RQ8RC07E1PN install -r <apk>` (preserva dados; **nao** usar
  `-r` com pacote publico; nao desinstalar). `adb logcat -c` antes de abrir; abrir o app
  (`adb shell am start -n br.com.artur.pokeafk/app.idlelune.MainActivity`).

**Validacao no aparelho (checklist):**
- [ ] 10.5 **Logcat limpo:** `adb logcat -d` filtrar `FATAL EXCEPTION`, `AndroidRuntime`,
  `Uncaught`, `bridge ausente`, `Falha ao injetar Hub`, `IdleLuneHub` (erros). Console da
  pagina aparece com tag `chromium` (`CONSOLE`); nenhum erro novo dos scripts do Hub.
- [ ] 10.6 **Injecao nas telas PokeIdle (CDP via adb forward no WebView da tela 0):**
  - `window.__ilHubShim` existe com `{ready:true, transport:'webmessage'|'jsinterface', role:'pane'}`;
    `window.__pokeidleHunt` existe; `window.__rateInjetadoNativamente === true`;
    `window.__rateMercadoInjetadoNativamente === true`; `typeof __ilHubEvery === 'function'`;
    `__ilHealth()` devolve 5 valores; `document.documentElement.dataset.pihIntervalo` existe.
  - Main frame: `typeof IdleLuneHub === 'object'` (WebMessage) ou `IdleLuneHubFallback` presente
    (fallback); iframe de outra origem (Turnstile) tem `typeof IdleLuneHub === 'undefined'` e
    `typeof window.__ilHub === 'undefined'`.
  - Standby: trocar para outra tela e conferir por CDP que `__ilHealth()` avanca os quadros
    (pump) e que o visual do Auto Hunt/Auto capturar continua presente.
  - Se o bundle unico de ~350 KB nao injetar (log de erro ou `__ilHubShim` ausente), dividir
    `HubBundle` em core+idle (duas chamadas `addDocumentStartJavaScript` em ordem) e repetir.
- [ ] 10.7 **Aba Hub:** abrir drawer → aba Hub; conferir visual (prints) e:
  - Auto capturar liga/desliga: apos alternar, via CDP `chrome.storage.local.get(['enabled'])`
    reflete e o checkbox `.pih-capt input` do jogo acompanha; `intervalMs` +/- (min 150, max
    5000, passo 50) persiste e `dataset.pihIntervalo` muda.
  - Potencial: alternar `hub_potencial` com a tela na colecao/cofre: selos `.pip-pot` e
    `.pip-barra` somem ao desligar e voltam ao ligar sem recarregar.
  - Resgate do Passe: alternar `hub_passe_auto` persiste; status por tela aparece
    (`passe_ultimo`/`passe_proxima`); nao forcar resgate (esperar `tem-premio`).
  - Persistencia: `am force-stop br.com.artur.pokeafk`, reabrir; toggles/intervalo persistem
    (`hub_storage.json` gravado no `onStop`).
- [ ] 10.8 **Cockpit:** botao "Abrir Cockpit do Rotom Sniper" → abre em paisagem com barra
  Voltar + titulo; `__ilHubShim.role === 'cockpit'`, `transport` ativo, `typeof IdleLuneHub === 'object'`
  (ou fallback); seletor `Tela 1..5` com nomes das telas (`tabs.query`); layout caber na tela
  (ajustar zoom/CSS se necessario).
  - **Global x por tela:** semear via CDP por tela: `rotom_player_gold = 111 + i` e
    `rotom_my_listings = [{...i}]`/`rotom_sniper_logs` distintos; no Cockpit, trocar o seletor e
    ver `#val-coins`, anuncios e logs mudarem sem misturar; alterar uma regra no Cockpit e
    conferir via CDP que as 5 telas receberam `rotom_sniper_rules` novo (onChanged) e o Sniper
    ativo (HUD) continua.
  - **Exportar:** clicar Exportar → toast com caminho; `adb shell ls /sdcard/Download/IdleLune/`
    mostra `rotom-sniper-config-AAAA-MM-DD.json`; conteudo JSON tem `app:"rotom-sniper"`.
  - **Importar:** `adb push` de um JSON valido para `/sdcard/Download/`; Importar → seletor de
    arquivos → confirmar alerta; regras substituidas nas 5 telas. Se o picker/leitura de
    `content://` falhar com `allowContentAccess`, revisar e registrar.
  - **Voltar** fecha o Cockpit e o Idle Lune continua com as 5 telas rodando; logcat sem erro.
- [ ] 10.9 **Multi-conta/isolamento:** duas telas com saldos/anuncios diferentes; cada tela le
  so o proprio (`chrome.storage.local.get(['rotom_player_gold'])` via CDP); remover chave
  global pela tela (`chrome.storage.local.remove(['enabled'])`) nao apaga `enabled`; subframe
  de outra origem sem bridge.
- [ ] 10.10 **Logins preservados:** conferir visualmente que as 5 telas continuam logadas
  (sem novo login); `alerta-email` intocado (checagem SSH opcional: crontab e status).
- [ ] 10.11 **Estabilidade:** apos ~5–10 min com 5 telas, `dumpsys battery` (temperatura) e
  `dumpsys thermalservice` estaveis, app em foreground, sem FATAL; ciclo de vida (abrir
  Cockpit e voltar 2–3 vezes) sem crash.

**Fechamento:**
- [ ] 10.12 Aplicar correcoes encontradas (commits locais `1.5.0: ajustes apos validacao no S20 FE`).
- [ ] 10.13 Reverter `WEBVIEW_DEBUG = false`; rebuild final privado
  (`testDebugUnitTest lint assembleRelease -PappId=br.com.artur.pokeafk`); verificar
  assinatura/pacote/versao; copiar para `rel150\idle-lune-v1.5.0-s20fe.apk`; `install -r`;
  abrir, conferir logcat limpo e 5 telas logadas.
- [ ] 10.14 Restaurar `keystore.properties` publico (`storeFile=keys/public-release.keystore` +
  credenciais do backup) e confirmar que `git status` nao mostra `keystore.properties` alterado.
- [ ] 10.15 Commit final local (se houver algo pendente). **Nao** fazer push, tag ou release.
  Reportar ao usuario o resultado da validacao e perguntar se pode publicar (D-034). O APK
  v1.4.0 continua em `...\idlelune-test\rel140\` como rollback.

---

## Auto-revisao do plano

- **Cobertura da spec:** bridge WebMessageListener + fallback token (T3/T5), protocolo/ACL
  (T2/T5), `HubStore` global x por tela + whitelist + `ruleBought` atomico + persistencia
  atomica debounced (T1/T5), `hub-shim.js` com storage/runtime/tabs/onChanged/`__ilHubEvery`/
  `setPane` (T3), bundle document-start so frame principal + assets adaptados sem voto/anti-
  inatividade/getURL (T3/T4/T6), loops criticos em rAF (T4), Potencial dinamico (T4), Passe
  opt-in com status por tela (T4/T7), Cockpit com WebViewAssetLoader/seletor/export/import/
  ChromeClient/landscape (T8), aba Hub nativa com todos os controles e dicas (T7), strings
  pt/en (T7), versao 1.5.0/code 9 + avisos/creditos/docs/D-037 (T9), build privado + validacao
  S20 FE + restauracao do keystore + sem publicacao (T10).
- **Pontos de atencao verificados:** `WebMessageListener` so e injetado em origens nas regras
  e o `sourceOrigin` e reconferido no Java; `isMainFrame` rejeitado; fallback com token so
  no `addJavascriptInterface`; Cockpit envia `pane` em toda requisicao (o Java nao adivinha o
  seletor); `evaluateJavascript` sempre via `runOnMain` (interface JavaBridge roda em thread
  propria); troca de tela no Cockpit atualiza dados por `dispatchStorage` sintetico usando os
  handlers existentes do `cockpit.js`; logs do Sniper limpos so na tela selecionada (skip do
  broadcast de `CLEAR_SNIPER_LOGS`); VIP do Cockpit usa `Boolean(newValue)`; `hub-token.js`
  resolve o token do fallback do Cockpit sem asset dinamico; `setDrawerOpen(true)` volta para
  Telas (comportamento existente preservado); `recoverWebView` re-anexa a bridge.
- **Sem placeholders/ambiguidades:** nomes de classes, metodos, ops, chaves de storage e
  strings estao definidos nas tarefas; valores de segredo nao aparecem no plano.

## Handoff de execucao

Plano salvo em `projects/idle-lune/docs/superpowers/plans/2026-12-26-pokeidle-hub-port.md`.
Escolher o modo de execucao:
1. **Subagent-driven (recomendado):** um subagente por tarefa, com revisao entre tarefas
   (`superpowers:subagent-driven-development`).
2. **Inline:** executar as tarefas nesta sessao (`superpowers:executing-plans`), com checkpoints.

