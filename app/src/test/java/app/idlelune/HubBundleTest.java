package app.idlelune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class HubBundleTest {

    @Test
    public void assembleOrdemEEnvelopamento() {
        String css = "body{color:\"red\"}\n/* \\ */";
        List<String> core = Arrays.asList("SHIM_CODE();", "CORE_A();", "CORE_B();");
        List<String> idle = Arrays.asList("IDLE_A();", "IDLE_B();");
        String out = HubBundle.assemble(css, core, idle, "abc123");

        assertTrue(out.startsWith("var __ilMain=false;try{__ilMain=(window.top===window);}catch(e){}if(__ilMain){(function(){"));
        int role = out.indexOf("window.__ilHubRole='pane';");
        int token = out.indexOf("window.__ilHubToken=\"abc123\";");
        int shim = out.indexOf("SHIM_CODE();");
        int style = out.indexOf("document.createElement('style')");
        int coreA = out.indexOf("CORE_A();");
        int coreB = out.indexOf("CORE_B();");
        int idleA = out.indexOf("IDLE_A();");
        int idleB = out.indexOf("IDLE_B();");
        assertTrue(role > 0);
        assertTrue(token > role);
        assertTrue(shim > token);
        assertTrue(style > shim);
        assertTrue(coreA > style);
        assertTrue(coreB > coreA);
        assertTrue(idleA > coreB);
        assertTrue(idleB > idleA);
        // fecha o IIFE externo no fim
        assertTrue(out.endsWith("})();}\n"));
        assertEquals(1, count(out, "if(__ilMain){"));
        // shim sem embrulho proprio; demais core embrulhados em IIFE
        assertTrue(out.contains("SHIM_CODE();\n;\n"));
        assertTrue(out.contains(";(function(){\nCORE_A();\n})();"));
        assertTrue(out.contains(";(function(){\nCORE_B();\n})();"));
        assertFalse(out.contains("(function(){\nSHIM_CODE();"));
        // idle embrulhados em __ilReady
        assertTrue(out.contains(";(function(){ __ilReady(function(){\nIDLE_A();\n}); })();"));
        assertTrue(out.contains(";(function(){ __ilReady(function(){\nIDLE_B();\n}); })();"));
        assertTrue(out.contains("function __ilReady(fn)"));
        assertTrue(out.contains("DOMContentLoaded"));
        assertTrue(out.contains("{once:true}"));
        // nao fecha o IIFE antes do fim
        assertFalse(out.substring(0, out.length() - 5).contains("})();}"));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void cssViraStringJsonValidaEEscapada() {
        String css = "a{content:\"x\\y\"}\n\t'z' <b>";
        String out = HubBundle.assemble(css, Collections.singletonList("SHIM();"),
                Collections.<String>emptyList(), null);
        int start = out.indexOf("s.textContent=") + "s.textContent=".length();
        int end = out.indexOf(";(document.head||document.documentElement)", start);
        String literal = out.substring(start, end);
        Object parsed = HubJson.parse(literal);
        assertTrue(parsed instanceof String);
        assertEquals(css, parsed);
        assertFalse(out.contains("__ilHubToken"));
    }

    @Test
    public void tokenAusenteQuandoNullEInjetadoQuandoPresente() {
        String sem = HubBundle.assemble("", Arrays.asList("SHIM();", "C();"), Collections.singletonList("I();"), null);
        assertFalse(sem.contains("__ilHubToken"));
        assertTrue(sem.indexOf("SHIM();") < sem.indexOf("document.createElement('style')"));
        String com = HubBundle.assemble("", Arrays.asList("SHIM();", "C();"), Collections.singletonList("I();"), "deadbeef");
        int token = com.indexOf("window.__ilHubToken=\"deadbeef\";");
        assertTrue(token > com.indexOf("window.__ilHubRole='pane';"));
        assertTrue(token < com.indexOf("SHIM();"));
    }

    @Test
    public void listasVaziasNaoQuebram() {
        String out = HubBundle.assemble(null, null, null, null);
        assertTrue(out.startsWith("var __ilMain=false"));
        assertTrue(out.endsWith("})();}\n"));
        assertTrue(out.contains("s.textContent=\"\""));
        assertFalse(out.contains("__ilReady(function(){\n"));
        assertFalse(out.contains("SHIM"));
    }

    @Test
    public void ordemDosAssetsDoBundle() {
        assertEquals("hub-shim.js", HubBundle.CORE_ASSETS.get(0));
        assertEquals("hook.js", HubBundle.CORE_ASSETS.get(1));
        assertEquals("game.js", HubBundle.CORE_ASSETS.get(2));
        assertEquals("ritmo.js", HubBundle.CORE_ASSETS.get(3));
        assertEquals("engine.js", HubBundle.CORE_ASSETS.get(4));
        assertEquals("geo.js", HubBundle.CORE_ASSETS.get(5));
        assertEquals("ui.js", HubBundle.CORE_ASSETS.get(6));
        assertEquals("auto.js", HubBundle.CORE_ASSETS.get(7));
        assertEquals("items_db.js", HubBundle.CORE_ASSETS.get(8));
        assertEquals("injected.js", HubBundle.CORE_ASSETS.get(9));
        assertEquals("hub-boot.js", HubBundle.CORE_ASSETS.get(10));
        assertEquals(Arrays.asList("capture.js", "potencial.js", "rate.js", "mercado.js", "passe.js"),
                HubBundle.IDLE_ASSETS);
        assertEquals(Arrays.asList("ui.css", "potencial.css", "rate.css"), HubBundle.CSS_ASSETS);
        assertEquals("https://pokeidle.io", HubBundle.ORIGIN_RULE);
        assertEquals("https://*.pokeidle.io", HubBundle.ORIGIN_RULE_WILDCARD);
    }

    @Test
    public void shimRealExisteComContratoMinimo() {
        java.io.File shimFile = new java.io.File("src/main/assets/hub/hub-shim.js");
        assertTrue("hub-shim.js ausente", shimFile.isFile());
        String shim;
        try {
            shim = new String(java.nio.file.Files.readAllBytes(shimFile.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertTrue(shim.length() > 1000);
        assertFalse(shim.contains("getURL"));
        assertTrue(shim.contains("__ilHubEvery"));
        assertTrue(shim.contains("__ilHubAfter"));
        assertTrue(shim.contains("__ilHubCancel"));
        assertTrue(shim.contains("dispatchRawRuntimeMessage"));
        assertTrue(shim.contains("IdleLuneHubFallback"));
        assertTrue(shim.contains("addEventListener('message'"));
        assertTrue(shim.contains("receiveReply(ev ? ev.data : null)"));
        assertTrue(shim.contains("__ilHubShim"));
        assertTrue(shim.contains("hub.notify = function"));
        assertTrue(shim.contains("req('ui.notify'"));
        char last = 0;
        for (int i = shim.length() - 1; i >= 0; i--) {
            char c = shim.charAt(i);
            if (!Character.isWhitespace(c)) {
                last = c;
                break;
            }
        }
        assertEquals(';', last);
        // o shim real entra como primeiro core e monta um bundle valido
        String bundle = HubBundle.assemble("css{}", Collections.singletonList(shim), Collections.<String>emptyList(), null);
        assertTrue(bundle.contains("window.__ilHubShim"));
    }

    @Test
    public void cockpitRealExportaAsTresChavesParaReimportar() {
        java.io.File cockpitFile = new java.io.File("src/main/assets/hub/cockpit.js");
        assertTrue("cockpit.js ausente", cockpitFile.isFile());
        String cockpit;
        try {
            cockpit = new String(java.nio.file.Files.readAllBytes(cockpitFile.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        // Exportacao sempre grava as 3 chaves (mesmo sem regras salvas), senao o proprio
        // arquivo exportado e recusado na importacao (que exige rotom_sniper_rules array).
        assertTrue(cockpit.contains(
                "data.rotom_sniper_rules = Array.isArray(res.rotom_sniper_rules) ? res.rotom_sniper_rules : [];"));
        assertTrue(cockpit.contains("data.rotom_sniper_config = res.rotom_sniper_config || {"));
        assertTrue(cockpit.contains(
                "data.rotom_sniper_enabled = res.rotom_sniper_enabled !== undefined ? Boolean(res.rotom_sniper_enabled) : true;"));
        assertTrue(cockpit.contains("Array.isArray(data.rotom_sniper_rules)"));
        assertTrue(cockpit.contains("window.__ilHub.saveTextFile(nome, texto)"));
    }

    @Test
    public void hudDoSniperUsaAvisoNativoEFallbackCompacto() {
        java.io.File injectedFile = new java.io.File("src/main/assets/hub/injected.js");
        assertTrue("injected.js ausente", injectedFile.isFile());
        String injected;
        try {
            injected = new String(java.nio.file.Files.readAllBytes(injectedFile.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        // Dentro do app o toast vai pela pilula nativa (uma linha, sem bloquear toques).
        assertTrue(injected.contains("typeof window.__ilHub.notify === 'function'"));
        assertTrue(injected.contains("window.__ilHub.notify(title, message, type);"));
        // Fallback in-page compacto: rodape, uma linha com reticencias, ate 2 avisos.
        assertTrue(injected.contains("bottom: 12px"));
        assertTrue(injected.contains("text-overflow: ellipsis"));
        assertTrue(injected.contains("while (container.children.length >= 2)"));
        assertFalse(injected.contains("max-width: 330px"));
        assertFalse(injected.contains("pointer-events: auto"));
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        int idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) >= 0) {
            n++;
            idx += needle.length();
        }
        return n;
    }
}
