package app.idlelune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class HubJsonTest {

    @Test
    public void parseObjetoAninhadoEArray() {
        Object parsed = HubJson.parse(
                "{\"a\":1,\"b\":[true,false,null,\"x\"],\"c\":{\"d\":2.5,\"e\":-3}}");
        assertTrue(parsed instanceof LinkedHashMap);
        Map<?, ?> root = (Map<?, ?>) parsed;
        assertEquals(1L, root.get("a"));
        assertEquals(-3L, ((Map<?, ?>) root.get("c")).get("e"));
        assertEquals(2.5, ((Map<?, ?>) root.get("c")).get("d"));
        List<?> b = (List<?>) root.get("b");
        assertEquals(4, b.size());
        assertEquals(Boolean.TRUE, b.get(0));
        assertEquals(Boolean.FALSE, b.get(1));
        assertNull(b.get(2));
        assertEquals("x", b.get(3));
    }

    @Test
    public void parseStringComEscapesEUnicode() {
        Object parsed = HubJson.parse("\"linha1\\nlinha2 \\\"aspas\\\" barra\\\\ \\u00e9 \\t \\/\"");
        assertEquals("linha1\nlinha2 \"aspas\" barra\\ \u00e9 \t /", parsed);
    }

    @Test
    public void parseNumerosInteirosEFracionarios() {
        assertEquals(800L, HubJson.parse("800"));
        assertEquals(-42L, HubJson.parse("-42"));
        assertEquals(1.0E3, HubJson.parse("1e3"));
        assertEquals(2.5, HubJson.parse("2.5"));
        assertEquals(0.001, HubJson.parse("1e-3"));
    }

    @Test
    public void stringifyObjetoAninhadoEArredonda() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("a", 1L);
        root.put("b", 800.0);
        root.put("c", 2.5);
        root.put("d", null);
        List<Object> list = new ArrayList<>();
        list.add(true);
        list.add("x\"y\\z\n\u00e9");
        root.put("e", list);
        String json = HubJson.stringify(root);
        assertEquals("{\"a\":1,\"b\":800,\"c\":2.5,\"d\":null,\"e\":[true,\"x\\\"y\\\\z\\n\u00e9\"]}", json);
        Object again = HubJson.parse(json);
        assertTrue(HubJson.same(root, again));
    }

    @Test
    public void stringifyNullETiposSimples() {
        assertEquals("null", HubJson.stringify(null));
        assertEquals("\"oi\"", HubJson.stringify("oi"));
        assertEquals("true", HubJson.stringify(Boolean.TRUE));
        assertEquals("[]", HubJson.stringify(new ArrayList<>()));
        assertEquals("{}", HubJson.stringify(new LinkedHashMap<>()));
    }

    @Test
    public void stringifyNaoFinitoViraNull() {
        assertEquals("null", HubJson.stringify(Double.NaN));
        assertEquals("null", HubJson.stringify(Double.POSITIVE_INFINITY));
        assertEquals("null", HubJson.stringify(Float.NEGATIVE_INFINITY));
    }

    @Test
    public void copyNaoCompartilhaReferencias() {
        Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("k", "v");
        List<Object> list = new ArrayList<>();
        list.add(inner);
        Map<String, Object> src = new LinkedHashMap<>();
        src.put("list", list);
        Map<String, Object> copy = castMap(HubJson.copy(src));
        inner.put("k", "mudou");
        list.add("novo");
        assertEquals("v", castMap(castList(copy.get("list")).get(0)).get("k"));
        assertEquals(1, castList(copy.get("list")).size());
        assertFalse(HubJson.same(src, copy));
    }

    @Test
    public void sameComparaNumerosPorValorEProfundamente() {
        assertTrue(HubJson.same(800L, 800.0));
        assertTrue(HubJson.same(800, 800L));
        assertTrue(HubJson.same(2.5, 2.5f));
        assertFalse(HubJson.same(1L, 2L));
        assertFalse(HubJson.same(1L, "1"));
        assertFalse(HubJson.same(null, 0L));
        assertTrue(HubJson.same(null, null));
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("x", 1L);
        a.put("y", "z");
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("y", "z");
        b.put("x", 1L);
        assertTrue(HubJson.same(a, b));
        b.put("x", 2L);
        assertFalse(HubJson.same(a, b));
    }

    @Test
    public void jsonInvalidoLancaExcecao() {
        for (String bad : new String[]{"", "{", "[1,]", "{\"a\":}", "{\"a\" 1}", "01", "\"abc",
                "tru", "{\"a\":1,}", "1 2", "[1] x", "\"\\q\""}) {
            try {
                HubJson.parse(bad);
                fail("Deveria falhar: " + bad);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
        try {
            HubJson.parse(null);
            fail("null deveria falhar");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    @Test
    public void jsonProfundoDemaisLancaExcecao() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300; i++) sb.append('[');
        for (int i = 0; i < 300; i++) sb.append(']');
        try {
            HubJson.parse(sb.toString());
            fail("profundidade deveria falhar");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object o) {
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> castList(Object o) {
        return (List<Object>) o;
    }
}
