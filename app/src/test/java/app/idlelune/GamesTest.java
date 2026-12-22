package app.idlelune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Set;

public class GamesTest {

    @Test
    public void normalizesHostWithoutSchemeToHttpsWithSlash() {
        assertEquals("https://pokeidle.io/", Games.canonicalizeHttps("pokeidle.io"));
        assertEquals("https://pokeidle.io/", Games.canonicalizeHttps("  POKEIDLE.IO  "));
        assertEquals("https://pokeidle.io/", Games.canonicalizeHttps("https://pokeidle.io"));
    }

    @Test
    public void upgradesHttpToHttps() {
        assertEquals("https://example.com/", Games.canonicalizeHttps("http://example.com"));
        assertEquals("https://example.com/game?x=1#top",
                Games.canonicalizeHttps("HTTP://Example.com/game?x=1#top"));
    }

    @Test
    public void keepsPathQueryAndFragment() {
        assertEquals("https://example.com/game/abc?x=1#frag",
                Games.canonicalizeHttps("example.com/game/abc?x=1#frag"));
        assertEquals("https://example.com/?x=1", Games.canonicalizeHttps("https://example.com?x=1"));
        assertEquals("https://example.com/#frag", Games.canonicalizeHttps("https://example.com#frag"));
    }

    @Test
    public void acceptsExplicitPortAndLowercasesIt() {
        assertEquals("https://example.com:8443/", Games.canonicalizeHttps("https://Example.COM:8443"));
        assertNull(Games.canonicalizeHttps("example.com:99999"));
        assertNull(Games.canonicalizeHttps("https://example.com:0/"));
    }

    @Test
    public void rejectsUnsafeOrMalformedUrls() {
        assertNull(Games.canonicalizeHttps(null));
        assertNull(Games.canonicalizeHttps(""));
        assertNull(Games.canonicalizeHttps("   "));
        assertNull(Games.canonicalizeHttps("javascript:alert(1)"));
        assertNull(Games.canonicalizeHttps("data:text/html,<h1>x</h1>"));
        assertNull(Games.canonicalizeHttps("mailto:a@b.com"));
        assertNull(Games.canonicalizeHttps("file:///etc/passwd"));
        assertNull(Games.canonicalizeHttps("ftp://example.com/file"));
        assertNull(Games.canonicalizeHttps("https://user:pass@example.com/"));
        assertNull(Games.canonicalizeHttps("https://exa mple.com/"));
        assertNull(Games.canonicalizeHttps("https://example.com/a b"));
        assertNull(Games.canonicalizeHttps("https://a..b/"));
        assertNull(Games.canonicalizeHttps("https://exemplo/"));
    }

    @Test
    public void normalizeFallsBackToDefault() {
        assertEquals(Games.URL_DEFAULT, Games.normalizeUrl(""));
        assertEquals(Games.URL_DEFAULT, Games.normalizeUrl(null));
        assertEquals(Games.URL_DEFAULT, Games.normalizeUrl("javascript:alert(1)"));
        assertEquals(Games.URL_POKEIDLE_IO, Games.normalizeUrl("pokeidle.io"));
        assertEquals(Games.URL_VALOR_IDLE, Games.normalizeUrl("https://valoridle.com.br"));
    }

    @Test
    public void recognizesCatalogHostsAndSubdomains() {
        assertTrue(Games.isGameHost("pokeidle.io"));
        assertTrue(Games.isGameHost("www.pokeidle.io"));
        assertTrue(Games.isGameHost("valoridle.com.br"));
        assertTrue(Games.isGameHost("PLAY.VALORIDLE.COM.BR"));
        assertFalse(Games.isGameHost("evilpokeidle.io"));
        assertFalse(Games.isGameHost("pokeidle.io.evil.com"));
        assertFalse(Games.isGameHost("example.com"));
        assertFalse(Games.isGameHost(null));
    }

    @Test
    public void customUrlsStayInAppForSameSiteAndSubdomains() {
        String pane = "https://example.com/game";
        assertTrue(Games.isAllowedInAppHost("example.com", pane));
        assertTrue(Games.isAllowedInAppHost("www.example.com", pane));
        assertTrue(Games.isAllowedInAppHost("pokeidle.io", pane));
        assertFalse(Games.isAllowedInAppHost("example.com.evil.net", pane));
        assertFalse(Games.isAllowedInAppHost("notexample.com", pane));
        assertFalse(Games.isAllowedInAppHost("accounts.google.com", pane));
    }

    @Test
    public void identifiesCustomUrls() {
        assertFalse(Games.isCustomUrl("https://pokeidle.io/"));
        assertFalse(Games.isCustomUrl("https://valoridle.com.br/"));
        assertTrue(Games.isCustomUrl("https://example.com/idle"));
        assertTrue(Games.isCustomUrl("http://example.com/idle"));
        assertFalse(Games.isCustomUrl("invalid input"));
    }

    @Test
    public void originRulesCoverCatalogAndPaneHostWithoutWildcard() {
        Set<String> rules = Games.originRulesFor("https://pokeidle.io/");
        assertEquals(4, rules.size());
        assertTrue(rules.contains("https://pokeidle.io"));
        assertTrue(rules.contains("https://*.pokeidle.io"));
        assertTrue(rules.contains("https://valoridle.com.br"));
        assertTrue(rules.contains("https://*.valoridle.com.br"));
        assertFalse(rules.contains("*"));

        Set<String> custom = Games.originRulesFor("https://games.example.com:8443/play");
        assertTrue(custom.contains("https://games.example.com:8443"));
        assertTrue(custom.contains("https://*.games.example.com:8443"));
        assertFalse(custom.contains("*"));
    }

    @Test
    public void profileNamesAndPaneClampAreStable() {
        assertEquals("pane0", Games.profileName(0));
        assertEquals("pane7", Games.profileName(7));
        assertEquals(1, Games.clampPanes(0));
        assertEquals(8, Games.clampPanes(99));
        assertEquals(4, Games.clampPanes(4));
    }
}
