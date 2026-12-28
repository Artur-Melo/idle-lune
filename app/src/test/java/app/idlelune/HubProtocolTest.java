package app.idlelune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class HubProtocolTest {

    private static final class FakeHost implements HubProtocol.Host {
        Map<String, Object> runtimeResult;
        final List<String> runtimeCalls = new ArrayList<>();
        List<Map<String, Object>> tabs = new ArrayList<>();
        boolean tabsSendOk = true;
        int tabsSendTabId = -1;
        Map<String, Object> tabsSentMessage;
        String savePath = "/sdcard/Download/IdleLune/x.json";
        String savedName;
        String savedContent;
        HubProtocol.Role runtimeRole;
        int runtimePane;
        int notifyCount = 0;
        int notifyPane = -1;
        String notifyTitle;
        String notifyMessage;
        String notifyKind;

        @Override
        public Map<String, Object> runtimeMessage(HubProtocol.Role role, int pane, Map<String, Object> message) {
            runtimeRole = role;
            runtimePane = pane;
            runtimeCalls.add(String.valueOf(message.get("action")));
            return runtimeResult;
        }

        @Override
        public List<Map<String, Object>> tabsQuery() {
            return tabs;
        }

        @Override
        public boolean tabsSendMessage(int tabId, Map<String, Object> message) {
            tabsSendTabId = tabId;
            tabsSentMessage = message;
            return tabsSendOk;
        }

        @Override
        public String saveTextFile(String filename, String content) {
            savedName = filename;
            savedContent = content;
            return savePath;
        }

        @Override
        public void notify(int pane, String title, String message, String kind) {
            notifyCount++;
            notifyPane = pane;
            notifyTitle = title;
            notifyMessage = message;
            notifyKind = kind;
        }
    }

    private static Map<String, Object> parseReply(HubProtocol.Outcome out) {
        @SuppressWarnings("unchecked")
        Map<String, Object> reply = (Map<String, Object>) HubJson.parse(out.replyJson);
        return reply;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> resultOf(HubProtocol.Outcome out) {
        return (Map<String, Object>) parseReply(out).get("result");
    }

    private static String errorOf(HubProtocol.Outcome out) {
        Map<String, Object> reply = parseReply(out);
        assertEquals(Boolean.FALSE, reply.get("ok"));
        assertFalse(reply.containsKey("result"));
        return (String) reply.get("error");
    }

    private static HubProtocol.Outcome call(HubStore store, HubProtocol.Role role, int pane,
                                            String json, HubProtocol.Host host) {
        return HubProtocol.handle(store, role, pane, json, host);
    }

    @Test
    public void pingPaneECockpit() {
        HubStore store = HubStore.empty(null);
        HubProtocol.Outcome p = call(store, HubProtocol.Role.PANE, 2, "{\"id\":\"a\",\"op\":\"ping\"}", null);
        Map<String, Object> r = parseReply(p);
        assertEquals("a", r.get("id"));
        assertEquals(Boolean.TRUE, r.get("ok"));
        Map<String, Object> res = resultOf(p);
        assertEquals("pane", res.get("role"));
        assertEquals(2L, res.get("pane"));
        assertEquals(1L, res.get("version"));
        assertFalse(p.changed);
        assertTrue(p.broadcasts.isEmpty());

        Map<String, Object> c = resultOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"id\":1,\"op\":\"ping\",\"pane\":4}", null));
        assertEquals("cockpit", c.get("role"));
        assertEquals(4L, c.get("pane"));
        // ausente usa o parametro
        assertEquals(3L, resultOf(call(store, HubProtocol.Role.COCKPIT, 3, "{\"op\":\"ping\"}", null)).get("pane"));
        // cockpit com pane invalido
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"id\":1,\"op\":\"ping\",\"pane\":300}", null)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"id\":1,\"op\":\"ping\",\"pane\":\"1\"}", null)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"id\":1,\"op\":\"ping\",\"pane\":1.5}", null)));
        // pane ignora o campo pane da requisicao
        Map<String, Object> ignored = resultOf(call(store, HubProtocol.Role.PANE, 2,
                "{\"op\":\"ping\",\"pane\":\"lixo\"}", null));
        assertEquals(2L, ignored.get("pane"));
    }

    @Test
    public void storageGetMescladoPorTela() {
        HubStore store = HubStore.empty(null);
        call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"storage.set\",\"items\":{\"rotom_player_gold\":10,\"enabled\":true}}", null);
        call(store, HubProtocol.Role.PANE, 1, "{\"op\":\"storage.set\",\"items\":{\"rotom_player_gold\":99}}", null);

        Map<String, Object> p0 = resultOf(call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"storage.get\"}", null));
        assertEquals(10L, p0.get("rotom_player_gold"));
        assertEquals(true, p0.get("enabled"));

        Map<String, Object> c1 = resultOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"storage.get\",\"pane\":1}", null));
        assertEquals(99L, c1.get("rotom_player_gold"));
        assertEquals(true, c1.get("enabled"));

        Map<String, Object> withKeys = resultOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.get\",\"keys\":[\"rotom_player_gold\",\"nao\"]}", null));
        assertEquals(1, withKeys.size());
        assertEquals(10L, withKeys.get("rotom_player_gold"));

        Map<String, Object> defaults = resultOf(call(store, HubProtocol.Role.PANE, 2,
                "{\"op\":\"storage.get\",\"keys\":{\"intervalMs\":800,\"enabled\":false,\"hub_potencial\":true}}", null));
        assertEquals(800L, defaults.get("intervalMs"));
        // valor existente (global) tem prioridade sobre o default
        assertEquals(true, defaults.get("enabled"));
        assertEquals(true, defaults.get("hub_potencial"));

        // formato enviado pelo shim: objeto de defaults no campo "defaults"
        Map<String, Object> shimDefaults = resultOf(call(store, HubProtocol.Role.PANE, 2,
                "{\"op\":\"storage.get\",\"defaults\":{\"intervalMs\":800,\"rotom_player_gold\":0}}", null));
        assertEquals(800L, shimDefaults.get("intervalMs"));
        assertEquals(0L, shimDefaults.get("rotom_player_gold"));
    }

    @Test
    public void storageSetGeraBroadcastsSeparadosPorEscopo() {
        HubStore store = HubStore.empty(null);
        HubProtocol.Outcome out = call(store, HubProtocol.Role.PANE, 0,
                "{\"id\":1,\"op\":\"storage.set\",\"items\":{\"rotom_player_gold\":10}}", null);
        assertEquals(Boolean.TRUE, parseReply(out).get("ok"));
        assertTrue(out.changed);
        assertEquals(1, out.broadcasts.size());
        HubProtocol.Broadcast b = out.broadcasts.get(0);
        assertEquals(Integer.valueOf(0), b.pane);
        @SuppressWarnings("unchecked")
        Map<String, Object> ch = (Map<String, Object>) b.changes.get("rotom_player_gold");
        assertNull(ch.get("oldValue"));
        assertEquals(10L, ch.get("newValue"));
        assertTrue(ch.containsKey("oldValue"));

        HubProtocol.Outcome global = call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.set\",\"items\":{\"enabled\":true}}", null);
        assertEquals(1, global.broadcasts.size());
        assertNull(global.broadcasts.get(0).pane);
        assertTrue(global.broadcasts.get(0).changes.containsKey("enabled"));

        HubProtocol.Outcome mixed = call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.set\",\"items\":{\"enabled\":false,\"rotom_player_gold\":20}}", null);
        assertEquals(2, mixed.broadcasts.size());
        assertNull(mixed.broadcasts.get(0).pane);
        assertTrue(mixed.broadcasts.get(0).changes.containsKey("enabled"));
        assertEquals(Integer.valueOf(0), mixed.broadcasts.get(1).pane);
        assertTrue(mixed.broadcasts.get(1).changes.containsKey("rotom_player_gold"));
        @SuppressWarnings("unchecked")
        Map<String, Object> gold = (Map<String, Object>) mixed.broadcasts.get(1).changes.get("rotom_player_gold");
        assertEquals(10L, gold.get("oldValue"));
        assertEquals(20L, gold.get("newValue"));

        // sem mudanca -> sem broadcast e changed=false
        HubProtocol.Outcome noop = call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.set\",\"items\":{\"rotom_player_gold\":20}}", null);
        assertFalse(noop.changed);
        assertTrue(noop.broadcasts.isEmpty());

        // cockpit com pane no corpo grava no bucket certo
        HubProtocol.Outcome c = call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"storage.set\",\"pane\":1,\"items\":{\"rotom_player_gold\":77}}", null);
        assertEquals(Integer.valueOf(1), c.broadcasts.get(0).pane);
        Map<String, Object> p1 = resultOf(call(store, HubProtocol.Role.PANE, 1, "{\"op\":\"storage.get\"}", null));
        assertEquals(77L, p1.get("rotom_player_gold"));
        Map<String, Object> p0 = resultOf(call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"storage.get\"}", null));
        assertEquals(20L, p0.get("rotom_player_gold"));

        // items ausente/invalido
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.set\"}", null)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.set\",\"items\":[]}", null)));
    }

    @Test
    public void storageRemoveRespeitaPapel() {
        HubStore store = HubStore.empty(null);
        call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.set\",\"items\":{\"enabled\":true,\"rotom_player_gold\":10}}", null);
        HubProtocol.Outcome out = call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.remove\",\"keys\":[\"enabled\",\"rotom_player_gold\"]}", null);
        assertEquals(1, out.broadcasts.size());
        assertEquals(Integer.valueOf(0), out.broadcasts.get(0).pane);
        assertTrue(out.broadcasts.get(0).changes.containsKey("rotom_player_gold"));
        Map<String, Object> left = resultOf(call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"storage.get\"}", null));
        assertEquals(true, left.get("enabled"));
        assertFalse(left.containsKey("rotom_player_gold"));
        @SuppressWarnings("unchecked")
        Map<String, Object> gone = (Map<String, Object>) out.broadcasts.get(0).changes.get("rotom_player_gold");
        assertEquals(10L, gone.get("oldValue"));
        assertTrue(gone.containsKey("newValue"));
        assertNull(gone.get("newValue"));

        HubProtocol.Outcome cock = call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"storage.remove\",\"keys\":\"enabled\"}", null);
        assertEquals(1, cock.broadcasts.size());
        assertNull(cock.broadcasts.get(0).pane);
        assertTrue(cock.broadcasts.get(0).changes.containsKey("enabled"));
        Map<String, Object> empty = resultOf(call(store, HubProtocol.Role.COCKPIT, 0, "{\"op\":\"storage.get\"}", null));
        assertFalse(empty.containsKey("enabled"));
    }

    @Test
    public void storageClearNaoApagaGlobais() {
        HubStore store = HubStore.empty(null);
        call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.set\",\"items\":{\"enabled\":true,\"rotom_player_gold\":10}}", null);
        call(store, HubProtocol.Role.PANE, 1,
                "{\"op\":\"storage.set\",\"items\":{\"rotom_player_gold\":20}}", null);
        HubProtocol.Outcome out = call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"storage.clear\"}", null);
        assertEquals(1, out.broadcasts.size());
        assertEquals(Integer.valueOf(0), out.broadcasts.get(0).pane);
        assertTrue(out.broadcasts.get(0).changes.containsKey("rotom_player_gold"));
        Map<String, Object> p0 = resultOf(call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"storage.get\"}", null));
        assertEquals(true, p0.get("enabled"));
        assertFalse(p0.containsKey("rotom_player_gold"));
        assertEquals(20L, resultOf(call(store, HubProtocol.Role.PANE, 1, "{\"op\":\"storage.get\"}", null)).get("rotom_player_gold"));
        assertFalse(call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"storage.clear\"}", null).changed);
    }

    @Test
    public void whitelistIgnoraChavesProibidas() {
        HubStore store = HubStore.empty(null);
        HubProtocol.Outcome out = call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"storage.set\",\"items\":{\"foo\":1,\"voto_proxima\":2,\"VOTO_AUTO\":true}}", null);
        assertFalse(out.changed);
        assertTrue(out.broadcasts.isEmpty());
        assertTrue(resultOf(call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"storage.get\"}", null)).isEmpty());
        HubProtocol.Outcome rem = call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"storage.remove\",\"keys\":\"foo\"}", null);
        assertFalse(rem.changed);
    }

    @Test
    public void tabsQueryESendMessageSoCockpit() {
        HubStore store = HubStore.empty(null);
        FakeHost host = new FakeHost();
        Map<String, Object> tab = new LinkedHashMap<>();
        tab.put("id", 0L);
        tab.put("url", "https://pokeidle.io");
        tab.put("active", true);
        tab.put("title", "Tela 1");
        host.tabs.add(tab);

        assertEquals("forbidden", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"tabs.query\",\"query\":{}}", host)));
        assertEquals("forbidden", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"tabs.sendMessage\",\"tabId\":0,\"message\":{\"action\":\"X\"}}", host)));

        HubProtocol.Outcome q = call(store, HubProtocol.Role.COCKPIT, 0, "{\"op\":\"tabs.query\",\"query\":{}}", host);
        @SuppressWarnings("unchecked")
        List<Object> tabs = (List<Object>) parseReply(q).get("result");
        assertEquals(1, tabs.size());
        assertEquals("Tela 1", ((Map<?, ?>) tabs.get(0)).get("title"));

        HubProtocol.Outcome s = call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"tabs.sendMessage\",\"tabId\":2,\"message\":{\"action\":\"FETCH_MY_LISTINGS\"}}", host);
        assertEquals(Boolean.TRUE, resultOf(s).get("ok"));
        assertEquals(2, host.tabsSendTabId);
        assertEquals("FETCH_MY_LISTINGS", host.tabsSentMessage.get("action"));

        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"tabs.sendMessage\",\"tabId\":\"x\",\"message\":{}}", host)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"tabs.sendMessage\",\"tabId\":1}", host)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"tabs.sendMessage\",\"tabId\":-1,\"message\":{}}", host)));
        host.tabsSendOk = false;
        assertEquals("tab_not_found", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"tabs.sendMessage\",\"tabId\":1,\"message\":{\"a\":1}}", host)));
        assertEquals("tab_not_found", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"tabs.sendMessage\",\"tabId\":1,\"message\":{\"a\":1}}", null)));
    }

    @Test
    public void runtimeSendMessageAceitaSoOpenCockpit() {
        HubStore store = HubStore.empty(null);
        FakeHost host = new FakeHost();
        HubProtocol.Outcome out = call(store, HubProtocol.Role.PANE, 1,
                "{\"op\":\"runtime.sendMessage\",\"message\":{\"action\":\"OPEN_COCKPIT\"}}", host);
        assertEquals(Boolean.TRUE, resultOf(out).get("ok"));
        assertEquals(Collections.singletonList("OPEN_COCKPIT"), host.runtimeCalls);
        assertEquals(HubProtocol.Role.PANE, host.runtimeRole);
        assertEquals(1, host.runtimePane);

        host.runtimeResult = Collections.singletonMap("custom", true);
        HubProtocol.Outcome custom = call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"runtime.sendMessage\",\"message\":{\"action\":\"OPEN_COCKPIT\"}}", host);
        assertEquals(true, resultOf(custom).get("custom"));

        assertEquals("unsupported_action", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"runtime.sendMessage\",\"message\":{\"action\":\"OUTRA\"}}", host)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"runtime.sendMessage\"}", host)));
    }

    @Test
    public void sniperRuleBought() {
        HubStore store = HubStore.empty(null);
        List<Object> rules = new ArrayList<>();
        Map<String, Object> r1 = new LinkedHashMap<>();
        r1.put("id", 123L);
        r1.put("totalBought", 5L);
        rules.add(r1);
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("rotom_sniper_rules", rules);
        call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"storage.set\",\"items\":" + HubJson.stringify(items) + "}", null);

        // ruleId numerico (Long) e qty default 1
        HubProtocol.Outcome out = call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"sniper.ruleBought\",\"ruleId\":123}", null);
        assertEquals(true, resultOf(out).get("changed"));
        assertEquals(1, out.broadcasts.size());
        assertNull(out.broadcasts.get(0).pane);
        assertTrue(out.broadcasts.get(0).changes.containsKey("rotom_sniper_rules"));
        @SuppressWarnings("unchecked")
        List<Object> after = (List<Object>) store.getGlobal().get("rotom_sniper_rules");
        assertEquals(6L, ((Map<?, ?>) after.get(0)).get("totalBought"));

        // string canonica + qty
        HubProtocol.Outcome out2 = call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"sniper.ruleBought\",\"pane\":1,\"ruleId\":\"123\",\"qty\":1000}", null);
        assertEquals(true, resultOf(out2).get("changed"));
        after = (List<Object>) store.getGlobal().get("rotom_sniper_rules");
        assertEquals(1006L, ((Map<?, ?>) after.get(0)).get("totalBought"));

        // regra inexistente
        HubProtocol.Outcome miss = call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"sniper.ruleBought\",\"ruleId\":\"999\"}", null);
        assertEquals(false, resultOf(miss).get("changed"));
        assertTrue(miss.broadcasts.isEmpty());
        assertFalse(miss.changed);

        for (String bad : new String[]{"{\"op\":\"sniper.ruleBought\"}",
                "{\"op\":\"sniper.ruleBought\",\"ruleId\":123,\"qty\":0}",
                "{\"op\":\"sniper.ruleBought\",\"ruleId\":123,\"qty\":1001}",
                "{\"op\":\"sniper.ruleBought\",\"ruleId\":123,\"qty\":1.5}",
                "{\"op\":\"sniper.ruleBought\",\"ruleId\":123,\"qty\":\"2\"}"}) {
            assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.PANE, 0, bad, null)));
        }
    }

    @Test
    public void saveTextFileHigienizaEProtege() {
        HubStore store = HubStore.empty(null);
        FakeHost host = new FakeHost();
        assertEquals("forbidden", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":\"a.json\",\"content\":\"{}\"}", host)));
        assertNull(host.savedName);

        HubProtocol.Outcome out = call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":\"../../a b.json\",\"content\":\"{\\\"x\\\":1}\"}", host);
        assertEquals("/sdcard/Download/IdleLune/x.json", resultOf(out).get("path"));
        assertEquals("a_b.json", host.savedName);
        assertEquals("{\"x\":1}", host.savedContent);

        call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":\"config\",\"content\":\"\"}", host);
        assertEquals("config.json", host.savedName);

        call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":\"..\",\"content\":\"\"}", host);
        assertEquals("config.json", host.savedName);

        call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":\"\",\"content\":\"\"}", host);
        assertEquals("config.json", host.savedName);

        String longName = new String(new char[200]).replace('\0', 'a');
        call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":\"" + longName + "\",\"content\":\"\"}", host);
        assertEquals(80, host.savedName.length());
        assertTrue(host.savedName.endsWith(".json"));
        assertEquals(80, HubProtocol.sanitizeFilename(longName + ".json").length());
        assertEquals("config.json", HubProtocol.sanitizeFilename("a/b/"));
        assertEquals("_._", HubProtocol.sanitizeFilename(" . "));

        host.savePath = null;
        assertEquals("save_failed", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":\"a.json\",\"content\":\"{}\"}", host)));
        assertEquals("save_failed", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":\"a.json\",\"content\":\"{}\"}", null)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":\"a.json\"}", host)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.saveTextFile\",\"filename\":1,\"content\":\"\"}", host)));

        StringBuilder huge = new StringBuilder("{\"op\":\"cockpit.saveTextFile\",\"filename\":\"a.json\",\"content\":\"");
        huge.append(new String(new char[HubProtocol.MAX_CONTENT_CHARS + 1]).replace('\0', 'a'));
        huge.append("\"}");
        assertEquals("too_large", errorOf(HubProtocol.handle(store, HubProtocol.Role.COCKPIT, 0, huge.toString(), host)));
    }

    @Test
    public void setPaneSoCockpit() {
        HubStore store = HubStore.empty(null);
        assertEquals("forbidden", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"cockpit.setPane\",\"pane\":2}", null)));
        assertEquals(2L, resultOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.setPane\",\"pane\":2}", null)).get("pane"));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.setPane\",\"pane\":256}", null)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"cockpit.setPane\"}", null)));
    }

    @Test
    public void errosDeProtocolo() {
        HubStore store = HubStore.empty(null);
        HubProtocol.Outcome bad = call(store, HubProtocol.Role.PANE, 0, "{nao json", null);
        assertEquals("bad_json", errorOf(bad));
        assertNull(parseReply(bad).get("id"));
        assertEquals("bad_json", errorOf(call(store, HubProtocol.Role.PANE, 0, "[1,2]", null)));
        assertEquals("bad_json", errorOf(call(store, HubProtocol.Role.PANE, 0, "\"x\"", null)));
        assertEquals("bad_json", errorOf(call(store, HubProtocol.Role.PANE, 0, null, null)));

        HubProtocol.Outcome noOp = call(store, HubProtocol.Role.PANE, 0, "{\"id\":\"abc\"}", null);
        assertEquals("bad_request", errorOf(noOp));
        assertEquals("abc", parseReply(noOp).get("id"));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.PANE, 0, "{\"op\":1,\"id\":2}", null)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"\"}", null)));

        HubProtocol.Outcome unknown = call(store, HubProtocol.Role.PANE, 0,
                "{\"id\":\"x\",\"op\":\"chess\"}", null);
        assertEquals("unknown_op", errorOf(unknown));
        assertEquals("x", parseReply(unknown).get("id"));

        HubProtocol.Outcome numericId = call(store, HubProtocol.Role.PANE, 0, "{\"id\":7,\"op\":\"ping\"}", null);
        assertEquals(7L, parseReply(numericId).get("id"));
        HubProtocol.Outcome weirdId = call(store, HubProtocol.Role.PANE, 0, "{\"id\":true,\"op\":\"ping\"}", null);
        assertNull(parseReply(weirdId).get("id"));
        Map<String, Object> noId = parseReply(call(store, HubProtocol.Role.PANE, 0, "{\"op\":\"ping\"}", null));
        assertTrue(noId.containsKey("id"));
        assertNull(noId.get("id"));

        StringBuilder huge = new StringBuilder("{\"id\":1,\"op\":\"ping\",\"x\":\"");
        huge.append(new String(new char[HubProtocol.MAX_REQUEST_CHARS]).replace('\0', 'a'));
        huge.append("\"}");
        HubProtocol.Outcome tooLarge = call(store, HubProtocol.Role.PANE, 0, huge.toString(), null);
        assertEquals("too_large", errorOf(tooLarge));
        assertNull(parseReply(tooLarge).get("id"));

        // id string preservado, inclusive com acento/emoji
        Map<String, Object> utf = parseReply(call(store, HubProtocol.Role.PANE, 0,
                "{\"id\":\"a\\u00e9\",\"op\":\"ping\"}", null));
        assertEquals("a\u00e9", utf.get("id"));
    }

    @Test
    public void uiNotifySoDePaneComTextoHigienizado() {
        HubStore store = HubStore.empty(null);
        FakeHost host = new FakeHost();
        HubProtocol.Outcome out = call(store, HubProtocol.Role.PANE, 2,
                "{\"id\":\"n1\",\"op\":\"ui.notify\",\"title\":\"DISPARANDO\\n COMPRA\","
                        + "\"message\":\"  Comprando 8x Bronze Boss Token   por 7 Gemas  \","
                        + "\"kind\":\"scheduled\"}", host);
        Map<String, Object> reply = parseReply(out);
        assertEquals("n1", reply.get("id"));
        assertEquals(Boolean.TRUE, reply.get("ok"));
        assertEquals(Boolean.TRUE, resultOf(out).get("shown"));
        assertEquals(1, host.notifyCount);
        assertEquals(2, host.notifyPane);
        assertEquals("DISPARANDO COMPRA", host.notifyTitle);
        assertEquals("Comprando 8x Bronze Boss Token por 7 Gemas", host.notifyMessage);
        assertEquals("warning", host.notifyKind);

        // tipo desconhecido vira info; kind confirmado vira success
        call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"ui.notify\",\"title\":\"X\",\"message\":\"Y\",\"kind\":\"qualquer\"}", host);
        assertEquals("info", host.notifyKind);
        call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"ui.notify\",\"title\":\"X\",\"message\":\"Y\",\"kind\":\"confirmed\"}", host);
        assertEquals("success", host.notifyKind);

        // truncamento e texto vazio
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 400; i++) big.append('a');
        call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"ui.notify\",\"title\":\"" + big + "\",\"message\":\"" + big + "\"}", host);
        assertEquals(HubProtocol.MAX_NOTIFY_TITLE, host.notifyTitle.length());
        assertEquals(HubProtocol.MAX_NOTIFY_MESSAGE, host.notifyMessage.length());

        int before = host.notifyCount;
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"ui.notify\",\"title\":\"  \\n \",\"message\":\"\"}", host)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"ui.notify\",\"title\":\"X\"}", host)));
        assertEquals("bad_request", errorOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"ui.notify\",\"title\":1,\"message\":\"Y\"}", host)));
        assertEquals(before, host.notifyCount);

        // ACL: Cockpit nao dispara aviso
        assertEquals("forbidden", errorOf(call(store, HubProtocol.Role.COCKPIT, 0,
                "{\"op\":\"ui.notify\",\"title\":\"X\",\"message\":\"Y\"}", host)));
        assertEquals(before, host.notifyCount);

        // sem host nao explode
        assertEquals(Boolean.TRUE, resultOf(call(store, HubProtocol.Role.PANE, 0,
                "{\"op\":\"ui.notify\",\"title\":\"X\",\"message\":\"Y\"}", null)).get("shown"));
    }
}
