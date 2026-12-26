package app.idlelune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class HubStoreTest {

    private static final String[] PANE_KEYS = {
            "rotom_player_gold", "rotom_player_orbs", "rotom_player_diamonds",
            "rotom_player_vip", "rotom_my_listings", "rotom_sniper_logs",
            "passe_ultimo", "passe_proxima", "passe_status"
    };

    @Test
    public void whitelist() {
        for (String ok : new String[]{"enabled", "intervalMs", "rotom_sniper_rules",
                "pip_cache_v1", "hub_potencial", "hub_passe_auto", "passe_proxima", "rotom_x",
                "passe_x"}) {
            assertTrue("deveria aceitar " + ok, HubStore.isAllowedKey(ok));
        }
        for (String bad : new String[]{"foo", "voto_proxima", "VOTO_AUTO", "voto_jogo",
                "", null, "rotom", "pipe_x", "passe"}) {
            assertFalse("deveria rejeitar " + bad, HubStore.isAllowedKey(bad));
        }
    }

    @Test
    public void chavesDeTelaEGlobais() {
        for (String key : PANE_KEYS) {
            assertTrue(key + " deveria ser de tela", HubStore.isPaneKey(key));
        }
        for (String key : new String[]{"rotom_sniper_rules", "rotom_market_catalog",
                "hub_passe_auto", "hub_potencial", "enabled", "intervalMs", "pip_cache_v1"}) {
            assertFalse(key + " deveria ser global", HubStore.isPaneKey(key));
        }
    }

    @Test
    public void setEGetPorTela() {
        HubStore store = HubStore.empty(null);
        Map<String, Object> p0 = new LinkedHashMap<>();
        p0.put("rotom_player_gold", 111L);
        p0.put("hub_potencial", true);
        p0.put("enabled", true);
        Map<String, Object> changes = store.set(0, p0);
        assertEquals(3, changes.size());
        assertTrue(changes.containsKey("rotom_player_gold"));
        assertTrue(changes.containsKey("hub_potencial"));
        assertTrue(changes.containsKey("enabled"));

        Map<String, Object> p1 = new LinkedHashMap<>();
        p1.put("rotom_player_gold", 222L);
        store.set(1, p1);

        assertEquals(111L, store.get(0, null).get("rotom_player_gold"));
        assertEquals(222L, store.get(1, null).get("rotom_player_gold"));
        assertEquals(true, store.get(0, null).get("hub_potencial"));
        assertEquals(true, store.get(0, null).get("enabled"));
        // globais nao estao no bucket
        assertFalse(store.getPaneOnly(0).containsKey("enabled"));
        assertTrue(store.getPaneOnly(0).containsKey("rotom_player_gold"));
        assertFalse(store.getPaneOnly(1).containsKey("hub_potencial"));
        assertEquals(Collections.singletonMap("rotom_player_gold", 222L),
                new LinkedHashMap<>(store.getPaneOnly(1)));
        // get global so tem globais
        Map<String, Object> g = store.getGlobal();
        assertEquals(true, g.get("enabled"));
        assertEquals(true, g.get("hub_potencial"));
        assertFalse(g.containsKey("rotom_player_gold"));
    }

    @Test
    public void getComDefaultsEListaEIgnoraNaoPermitidos() {
        HubStore store = HubStore.empty(null);
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("rotom_player_gold", 10L);
        items.put("enabled", true);
        items.put("foo", "ignorado");
        Map<String, Object> ch = store.set(0, items);
        assertEquals(2, ch.size());
        assertFalse(store.get(0, null).containsKey("foo"));

        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("rotom_player_gold", 5L);
        defaults.put("intervalMs", 800L);
        Map<String, Object> r = store.get(0, defaults);
        assertEquals(10L, r.get("rotom_player_gold"));
        assertEquals(800L, r.get("intervalMs"));

        Map<String, Object> none = store.get(1, defaults);
        assertEquals(5L, none.get("rotom_player_gold"));
        assertEquals(800L, none.get("intervalMs"));

        Map<String, Object> list = store.get(0, Arrays.asList("rotom_player_gold", "sumiu"));
        assertEquals(1, list.size());
        assertEquals(10L, list.get("rotom_player_gold"));
        Map<String, Object> one = store.get(0, "enabled");
        assertEquals(Collections.singletonMap("enabled", true), one);
        Map<String, Object> missing = store.get(0, "sumiu");
        assertTrue(missing.isEmpty());
    }

    @Test
    public void getRetornaCopiasProfundas() {
        HubStore store = HubStore.empty(null);
        Map<String, Object> listing = new LinkedHashMap<>();
        listing.put("price", 10L);
        List<Object> listings = new ArrayList<>();
        listings.add(listing);
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("rotom_my_listings", listings);
        store.set(0, items);
        listing.put("price", 99L);
        assertEquals(10L, ((Map<?, ?>) ((List<?>) store.getPaneOnly(0).get("rotom_my_listings")).get(0)).get("price"));
        @SuppressWarnings("unchecked")
        List<Object> read = (List<Object>) store.get(0, "rotom_my_listings").get("rotom_my_listings");
        ((Map<?, ?>) read.get(0)).clear();
        assertEquals(10L, ((Map<?, ?>) ((List<?>) store.getPaneOnly(0).get("rotom_my_listings")).get(0)).get("price"));
    }

    @Test
    public void setSoReportaAlteracoes() {
        HubStore store = HubStore.empty(null);
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("enabled", true);
        items.put("intervalMs", 800L);
        assertEquals(2, store.set(0, items).size());
        assertTrue(store.set(0, items).isEmpty());
        Map<String, Object> same = new LinkedHashMap<>();
        same.put("intervalMs", 800.0);
        assertTrue(store.set(0, same).isEmpty());
        Map<String, Object> diff = new LinkedHashMap<>();
        diff.put("enabled", false);
        diff.put("intervalMs", 800L);
        Map<String, Object> ch = store.set(0, diff);
        assertEquals(1, ch.size());
        HubStore.Change c = (HubStore.Change) ch.get("enabled");
        assertEquals(true, c.oldValue);
        assertEquals(false, c.newValue);
        assertEquals(true, c.toMap().get("oldValue"));
        assertEquals(false, c.toMap().get("newValue"));

        // null remove chave
        Map<String, Object> rem = new LinkedHashMap<>();
        rem.put("enabled", null);
        rem.put("nao_existe", null);
        Map<String, Object> rc = store.set(0, rem);
        assertEquals(1, rc.size());
        HubStore.Change gone = (HubStore.Change) rc.get("enabled");
        assertEquals(false, gone.oldValue);
        assertNull(gone.newValue);
        assertFalse(store.get(0, null).containsKey("enabled"));
    }

    @Test
    public void removePorTelaNaoApagaGlobal() {
        HubStore store = HubStore.empty(null);
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("rotom_player_gold", 10L);
        items.put("rotom_my_listings", new ArrayList<>());
        items.put("enabled", true);
        store.set(0, items);
        store.set(1, items);

        Map<String, Object> ch = store.remove(0, Arrays.asList("rotom_player_gold", "enabled"), false);
        assertEquals(1, ch.size());
        assertTrue(ch.containsKey("rotom_player_gold"));
        assertNull(store.getPaneOnly(0).get("rotom_player_gold"));
        assertEquals(10L, store.getPaneOnly(1).get("rotom_player_gold"));
        assertEquals(true, store.get(0, null).get("enabled"));

        // remove null na tela: so o bucket
        Map<String, Object> all = store.remove(0, null, false);
        assertEquals(1, all.size());
        assertTrue(all.containsKey("rotom_my_listings"));
        assertTrue(store.getPaneOnly(0).isEmpty());
        assertEquals(true, store.get(0, null).get("enabled"));
        assertEquals(2, store.getPaneOnly(1).size());
    }

    @Test
    public void removeNoCockpitApagaGlobal() {
        HubStore store = HubStore.empty(null);
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("enabled", true);
        items.put("rotom_player_gold", 10L);
        store.set(0, items);
        Map<String, Object> ch = store.remove(0, Collections.singletonList("enabled"), true);
        assertEquals(1, ch.size());
        assertFalse(store.get(0, null).containsKey("enabled"));
        assertEquals(10L, store.getPaneOnly(0).get("rotom_player_gold"));

        store.setGlobal(Collections.singletonMap("hub_passe_auto", true));
        Map<String, Object> all = store.remove(0, null, true);
        assertTrue(all.containsKey("hub_passe_auto"));
        assertTrue(all.containsKey("rotom_player_gold"));
        assertTrue(store.get(0, null).isEmpty());
    }

    @Test
    public void clearLimpaSoOBucket() {
        HubStore store = HubStore.empty(null);
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("rotom_player_gold", 10L);
        items.put("enabled", true);
        store.set(0, items);
        store.set(1, items);
        Map<String, Object> ch = store.clear(0);
        assertEquals(1, ch.size());
        assertTrue(store.getPaneOnly(0).isEmpty());
        assertEquals(10L, store.getPaneOnly(1).get("rotom_player_gold"));
        assertEquals(true, store.get(0, null).get("enabled"));
        assertTrue(store.clear(0).isEmpty());
    }

    @Test
    public void setGlobalIgnoraChavesDeTela() {
        HubStore store = HubStore.empty(null);
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("hub_potencial", false);
        items.put("rotom_sniper_rules", new ArrayList<>());
        items.put("rotom_player_gold", 999L);
        Map<String, Object> ch = store.setGlobal(items);
        assertEquals(2, ch.size());
        assertEquals(false, store.getGlobal().get("hub_potencial"));
        assertTrue(store.getGlobal().containsKey("rotom_sniper_rules"));
        assertFalse(store.getPaneOnly(0).containsKey("rotom_player_gold"));
    }

    @Test
    public void ruleBoughtIncrementaEAceitaIdCanonico() {
        HubStore store = HubStore.empty(null);
        List<Object> rules = new ArrayList<>();
        Map<String, Object> r1 = new LinkedHashMap<>();
        r1.put("id", 123L);
        r1.put("totalBought", 5L);
        Map<String, Object> r2 = new LinkedHashMap<>();
        r2.put("id", "abc");
        r2.put("nome", "outra");
        rules.add(r1);
        rules.add(r2);
        store.setGlobal(Collections.singletonMap("rotom_sniper_rules", rules));

        Map<String, Object> ch = store.ruleBought("123", 1);
        assertTrue(ch.containsKey("rotom_sniper_rules"));
        @SuppressWarnings("unchecked")
        List<Object> updated = (List<Object>) store.getGlobal().get("rotom_sniper_rules");
        assertEquals(6L, ((Map<?, ?>) updated.get(0)).get("totalBought"));
        assertFalse(((Map<?, ?>) updated.get(1)).containsKey("totalBought"));
        assertNull(((Map<?, ?>) updated.get(1)).get("totalBought"));
        // original nao foi mutado
        assertEquals(5L, r1.get("totalBought"));

        store.ruleBought("123.0", 3);
        @SuppressWarnings("unchecked")
        List<Object> u2 = (List<Object>) store.getGlobal().get("rotom_sniper_rules");
        assertEquals(9L, ((Map<?, ?>) u2.get(0)).get("totalBought"));

        store.ruleBought("abc", 0); // qty <= 0 -> 1
        @SuppressWarnings("unchecked")
        List<Object> u3 = (List<Object>) store.getGlobal().get("rotom_sniper_rules");
        assertEquals(1L, ((Map<?, ?>) u3.get(1)).get("totalBought"));

        assertTrue(store.ruleBought("nao_existe", 1).isEmpty());
        assertTrue(store.ruleBought(null, 1).isEmpty());
    }

    @Test
    public void ruleBoughtAtomicoComThreads() throws Exception {
        HubStore store = HubStore.empty(null);
        List<Object> rules = new ArrayList<>();
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("id", 7L);
        rule.put("totalBought", 0L);
        rules.add(rule);
        store.setGlobal(Collections.singletonMap("rotom_sniper_rules", rules));

        int threads = 8;
        int calls = 50;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        for (int t = 0; t < threads; t++) {
            new Thread(() -> {
                try {
                    start.await();
                    for (int i = 0; i < calls; i++) store.ruleBought("7", 1);
                } catch (InterruptedException ignored) {
                } finally {
                    done.countDown();
                }
            }).start();
        }
        start.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS));
        @SuppressWarnings("unchecked")
        List<Object> updated = (List<Object>) store.getGlobal().get("rotom_sniper_rules");
        assertEquals(400L, ((Map<?, ?>) updated.get(0)).get("totalBought"));
    }

    @Test
    public void toJsonFromJsonRoundTrip() {
        HubStore store = HubStore.empty(null);
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("enabled", true);
        items.put("intervalMs", 800L);
        items.put("hub_passe_auto", false);
        items.put("rotom_player_gold", 12345L);
        store.set(0, items);
        store.set(1, Collections.singletonMap("rotom_player_gold", 777L));
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("id", 5L);
        rule.put("totalBought", 2L);
        store.setGlobal(Collections.singletonMap("rotom_sniper_rules",
                new ArrayList<>(Collections.singletonList(rule))));

        String json = store.toJson();
        assertTrue(json.startsWith("{\"version\":1,"));
        HubStore back = HubStore.fromJson(json, null);
        assertEquals(store.toJson(), back.toJson());
        assertEquals(12345L, back.get(0, null).get("rotom_player_gold"));
        assertEquals(777L, back.getPaneOnly(1).get("rotom_player_gold"));
        assertEquals(true, back.get(0, null).get("enabled"));
        assertEquals(800L, back.get(0, null).get("intervalMs"));
        @SuppressWarnings("unchecked")
        List<Object> rules = (List<Object>) back.getGlobal().get("rotom_sniper_rules");
        assertEquals(2L, ((Map<?, ?>) rules.get(0)).get("totalBought"));
    }

    @Test
    public void fromJsonFiltraNaoPermitidosEValida() {
        HubStore store = HubStore.fromJson(
                "{\"version\":1,\"global\":{\"enabled\":true,\"foo\":1,\"passe_proxima\":5},"
                        + "\"panes\":{\"0\":{\"rotom_player_gold\":10,\"hub_x\":1,\"enabled\":false},\"1\":{\"rotom_player_gold\":20}}}",
                null);
        assertTrue(store.getGlobal().containsKey("enabled"));
        assertFalse(store.getGlobal().containsKey("foo"));
        // chave de tela nao e aceita no global (nem e migrada as cegas para uma tela)
        assertFalse(store.getGlobal().containsKey("passe_proxima"));
        assertNull(store.getPaneOnly(0).get("passe_proxima"));
        assertFalse(store.getPaneOnly(0).containsKey("enabled"));
        assertEquals(10L, store.getPaneOnly(0).get("rotom_player_gold"));
        assertEquals(20L, store.getPaneOnly(1).get("rotom_player_gold"));

        for (String bad : new String[]{"[]", "{\"version\":2,\"global\":{}}", "{\"version\":1,\"panes\":{\"x\":{}}}",
                "{\"version\":1,\"panes\":{\"0\":[]}}", "nao json"}) {
            try {
                HubStore.fromJson(bad, null);
                org.junit.Assert.fail("deveria falhar: " + bad);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
    }

    @Test
    public void onDirtySoQuandoMuda() {
        AtomicInteger dirty = new AtomicInteger();
        HubStore store = new HubStore(null, null, dirty::incrementAndGet);
        assertEquals(0, dirty.get());
        store.set(0, Collections.singletonMap("enabled", true));
        assertEquals(1, dirty.get());
        store.set(0, Collections.singletonMap("enabled", true));
        assertEquals(1, dirty.get());
        store.set(0, Collections.singletonMap("foo", 1L));
        assertEquals(1, dirty.get());
        store.remove(0, "rotom_player_gold", false);
        assertEquals(1, dirty.get());
        store.remove(0, "enabled", false);
        assertEquals(1, dirty.get());
        store.setGlobal(Collections.singletonMap("rotom_sniper_rules", new ArrayList<>()));
        assertEquals(2, dirty.get());
        store.ruleBought("x", 1);
        assertEquals(2, dirty.get());
        store.clear(0);
        assertEquals(2, dirty.get());
        store.set(0, Collections.singletonMap("rotom_player_gold", 1L));
        assertEquals(3, dirty.get());
        store.clear(0);
        assertEquals(4, dirty.get());
    }

    @Test
    public void construtorSanitizaDados() {
        Map<String, Object> g = new HashMap<>();
        g.put("enabled", true);
        g.put("foo", "x");
        g.put("passe_proxima", 123L);
        Map<Integer, Map<String, Object>> panes = new HashMap<>();
        Map<String, Object> b = new HashMap<>();
        b.put("rotom_player_gold", 5L);
        b.put("enabled", true);
        panes.put(0, b);
        HubStore store = new HubStore(g, panes, null);
        assertFalse(store.getGlobal().containsKey("foo"));
        assertEquals(true, store.getGlobal().get("enabled"));
        assertFalse(store.getPaneOnly(0).containsKey("enabled"));
        assertEquals(5L, store.getPaneOnly(0).get("rotom_player_gold"));
        assertNotNull(store.get(0, null));
    }
}
