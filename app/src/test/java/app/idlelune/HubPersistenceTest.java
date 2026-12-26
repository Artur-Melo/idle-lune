package app.idlelune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class HubPersistenceTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void openInexistenteCriaStoreVazio() throws Exception {
        File f = new File(tmp.getRoot(), "hub_storage.json");
        HubPersistence p = HubPersistence.open(f);
        try {
            assertTrue(p.store().get(0, null).isEmpty());
            assertFalse(f.exists());
        } finally {
            p.shutdown();
        }
    }

    @Test
    public void setFlushGravaEReabrirLe() throws Exception {
        File f = new File(tmp.getRoot(), "hub_storage.json");
        HubPersistence p = HubPersistence.open(f);
        Map<String, Object> items = new java.util.LinkedHashMap<>();
        items.put("enabled", true);
        items.put("intervalMs", 800L);
        items.put("rotom_player_gold", 10L);
        p.store().set(0, items);
        p.flush();
        String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        assertTrue(text.contains("\"enabled\":true"));
        assertTrue(HubJson.parse(text) instanceof Map);
        assertFalse(new File(tmp.getRoot(), "hub_storage.json.tmp").exists());
        p.shutdown();

        HubPersistence p2 = HubPersistence.open(f);
        try {
            assertEquals(true, p2.store().get(0, null).get("enabled"));
            assertEquals(800L, p2.store().get(0, null).get("intervalMs"));
            assertEquals(10L, p2.store().getPaneOnly(0).get("rotom_player_gold"));
        } finally {
            p2.shutdown();
        }
    }

    @Test
    public void jsonCorrompidoViraBadEStoreVazio() throws Exception {
        File f = new File(tmp.getRoot(), "hub_storage.json");
        Files.write(f.toPath(), "{isto nao e json".getBytes(StandardCharsets.UTF_8));
        HubPersistence p = HubPersistence.open(f);
        try {
            assertTrue(p.store().get(0, null).isEmpty());
            File bad = new File(tmp.getRoot(), "hub_storage.json.bad");
            assertTrue(bad.exists());
            assertEquals("{isto nao e json", new String(Files.readAllBytes(bad.toPath()), StandardCharsets.UTF_8));
            assertFalse(f.exists());
        } finally {
            p.shutdown();
        }
    }

    @Test
    public void versaoDesconhecidaViraBad() throws Exception {
        File f = new File(tmp.getRoot(), "hub_storage.json");
        Files.write(f.toPath(), "{\"version\":99,\"global\":{},\"panes\":{}}".getBytes(StandardCharsets.UTF_8));
        HubPersistence p = HubPersistence.open(f);
        try {
            assertTrue(p.store().get(0, null).isEmpty());
            assertTrue(new File(tmp.getRoot(), "hub_storage.json.bad").exists());
        } finally {
            p.shutdown();
        }
    }

    @Test
    public void debounceGravaSemFlush() throws Exception {
        File f = new File(tmp.getRoot(), "hub_storage.json");
        HubPersistence p = HubPersistence.open(f);
        try {
            p.store().set(0, Collections.singletonMap("rotom_player_gold", 55L));
            long deadline = System.currentTimeMillis() + 5000;
            while (!f.exists() && System.currentTimeMillis() < deadline) {
                Thread.sleep(25);
            }
            assertTrue("debounce deveria gravar", f.exists());
            String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            assertTrue(text.contains("55"));
        } finally {
            p.shutdown();
        }
    }

    @Test
    public void shutdownPersistePendencia() throws Exception {
        File f = new File(tmp.getRoot(), "hub_storage.json");
        HubPersistence p = HubPersistence.open(f);
        p.store().set(0, Collections.singletonMap("hub_passe_auto", true));
        p.shutdown();
        assertTrue(f.exists());
        String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        assertTrue(text.contains("\"hub_passe_auto\":true"));
    }

    @Test
    public void writeAtomicNaoDeixaTmpEmFalha() throws Exception {
        File dir = tmp.newFolder("ro");
        File target = new File(dir, "x.json");
        HubPersistence.writeAtomic(target, "{\"ok\":true}");
        assertEquals("{\"ok\":true}", new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8));
        assertFalse(new File(dir, "x.json.tmp").exists());
        // sobrescreve
        HubPersistence.writeAtomic(target, "{\"ok\":false}");
        assertEquals("{\"ok\":false}", new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void flushSemMudancasNaoCriaArquivo() throws Exception {
        File f = new File(tmp.getRoot(), "hub_storage.json");
        HubPersistence p = HubPersistence.open(f);
        try {
            p.flush();
            assertFalse(f.exists());
        } finally {
            p.shutdown();
        }
    }
}
