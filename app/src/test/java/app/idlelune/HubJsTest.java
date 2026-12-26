package app.idlelune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

public class HubJsTest {

    @Test
    public void stringVazia() {
        assertEquals("\"\"", HubJs.stringLiteral(""));
    }

    @Test
    public void escapaAspasBarrasEQuebras() {
        assertEquals("\"a\\\"b\\\\c\\nd\\re\\tf\"", HubJs.stringLiteral("a\"b\\c\nd\re\tf"));
    }

    @Test
    public void escapaControlesU2028EU2029() {
        String literal = HubJs.stringLiteral("x\u0001y\u2028z\u2029w");
        assertEquals("\"x\\u0001y\\u2028z\\u2029w\"", literal);
        assertFalse(literal.contains("\u2028"));
        assertFalse(literal.contains("\u2029"));
        assertFalse(literal.contains("\u0001"));
    }

    @Test
    public void literalEJsonValidoComMesmoConteudo() {
        String raw = "{\"app\":\"rotom-sniper\",\"texto\":\"linha 1\\nlinha 2 \\\"aspas\\\" \\\\ fim\"}";
        String literal = HubJs.stringLiteral(raw);
        assertTrue(literal.startsWith("\"") && literal.endsWith("\""));
        Object parsed = HubJson.parse(literal.replace("\"", "\""));
        assertEquals(raw, parsed);
    }

    @Test
    public void nullViraLiteralNull() {
        assertEquals("null", HubJs.stringLiteral(null));
    }

    @Test
    public void jsonComEscapesRoundTrip() {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("action", "UPDATE_SNIPER_RULES");
        msg.put("linha", "a\"b\\c\nd\te\u0002\u2028");
        String json = HubJson.stringify(msg);
        String literal = HubJs.stringLiteral(json);
        Object parsed = HubJson.parse(literal);
        assertTrue(parsed instanceof String);
        assertEquals(json, parsed);
        @SuppressWarnings("unchecked")
        Map<String, Object> back = (Map<String, Object>) HubJson.parse((String) parsed);
        assertEquals("UPDATE_SNIPER_RULES", back.get("action"));
        assertEquals(msg.get("linha"), back.get("linha"));
    }
}
