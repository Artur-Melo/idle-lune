package app.idlelune;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Constantes e utilitarios de URL do Idle Lune. Sem dependencias do Android para
 * permitir testes unitarios em JVM.
 *
 * Apenas URLs publicas de navegador; o app nao reutiliza codigo/ativos de terceiros.
 */
public final class Games {
    public static final String URL_POKEIDLE_IO = "https://pokeidle.io/";
    public static final String URL_VALOR_IDLE = "https://valoridle.com.br/";
    public static final String URL_DEFAULT = URL_POKEIDLE_IO;

    public static final String PREFS = "idlelune_prefs";
    /** Nome das preferencias usado ate a v1.2; migrado uma unica vez para {@link #PREFS}. */
    public static final String PREFS_LEGACY = "pokeafk_prefs";
    public static final String KEY_PANES = "panes";
    public static final String KEY_ACTIVE = "active";
    public static final String KEY_URL_PREFIX = "url_";
    public static final String KEY_HANDLE_Y = "handle_y";
    /** Modo AFK 24/7: mantem a tela acesa mesmo sem interacao (padrao: ligado). */
    public static final String KEY_AFK_24_7 = "afk_24_7";
    /** Modo de desempenho global (eco/balanced/performance). */
    public static final String KEY_PERF_MODE = "perf_mode";
    /** Mute geral: silencia o audio de todas as telas, inclusive a ativa. */
    public static final String KEY_MUTE_ALL = "mute_all";
    /** Alertas locais de saude (temperatura, carga, telas sem resposta). */
    public static final String KEY_HEALTH_ALERTS = "health_alerts";
    /** Nome personalizado da tela i (vazio = "Tela N"). */
    public static final String KEY_NAME_PREFIX = "name_";
    /** Tela i pausada (nao carrega nem roda ate retomar). */
    public static final String KEY_PAUSED_PREFIX = "paused_";

    public static final int DEFAULT_PANES = 4;
    public static final int MAX_PANES = 8;
    public static final int MIN_PANES = 1;

    /** Prefixo dos nomes de perfil do WebView (um perfil isolado por tela). */
    public static final String PROFILE_PREFIX = "pane";

    /**
     * Host DNS (ou IPv4) com porta opcional. Nao aceita userinfo, underscore,
     * esquemas exotericos nem caracteres de controle.
     */
    private static final String AUTHORITY_PATTERN =
            "(?i)[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"
                    + "(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*(?::\\d{1,5})?";

    private Games() {
    }

    public static String profileName(int index) {
        return PROFILE_PREFIX + index;
    }

    public static int clampPanes(int n) {
        if (n < MIN_PANES) return MIN_PANES;
        if (n > MAX_PANES) return MAX_PANES;
        return n;
    }

    /**
     * Converte a entrada em uma URL https canonica, ou {@code null} se invalida.
     *
     * <ul>
     *   <li>sem esquema: adiciona {@code https://}</li>
     *   <li>{@code http://}: promovido para {@code https://} (o app nao aceita cleartext)</li>
     *   <li>outros esquemas ({@code ftp:}, {@code javascript:}, {@code file:} etc.): invalido</li>
     *   <li>host em minusculas e {@code https://host} vira {@code https://host/}</li>
     * </ul>
     */
    public static String canonicalizeHttps(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        if (t.isEmpty()) return null;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c)) return null;
        }

        if (t.regionMatches(true, 0, "http://", 0, 7)) {
            t = "https://" + t.substring(7);
        } else if (t.regionMatches(true, 0, "https://", 0, 8)) {
            t = "https://" + t.substring(8);
        } else {
            if (t.contains("://")) return null;
            int colon = t.indexOf(':');
            int slash = t.indexOf('/');
            int query = t.indexOf('?');
            int hash = t.indexOf('#');
            int firstDelimiter = -1;
            if (slash >= 0) firstDelimiter = slash;
            if (query >= 0 && (firstDelimiter < 0 || query < firstDelimiter)) firstDelimiter = query;
            if (hash >= 0 && (firstDelimiter < 0 || hash < firstDelimiter)) firstDelimiter = hash;
            if (colon >= 0 && (firstDelimiter < 0 || colon < firstDelimiter)) {
                int end = firstDelimiter < 0 ? t.length() : firstDelimiter;
                String portPart = t.substring(colon + 1, end);
                if (portPart.isEmpty() || !portPart.matches("\\d{1,5}")) return null;
            }
            t = "https://" + t;
        }

        URI uri;
        try {
            uri = new URI(t);
        } catch (URISyntaxException e) {
            return null;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) return null;
        String authority = uri.getRawAuthority();
        if (authority == null || !authority.matches(AUTHORITY_PATTERN)) return null;
        if (authority.contains("..")) return null;
        if (uri.getRawUserInfo() != null) return null;

        String host = uri.getHost();
        if (host == null || host.isEmpty() || !host.contains(".")) return null;

        String lowerAuthority = authority.toLowerCase(Locale.ROOT);
        int portColon = lowerAuthority.lastIndexOf(':');
        if (portColon >= 0) {
            int port;
            try {
                port = Integer.parseInt(lowerAuthority.substring(portColon + 1));
            } catch (NumberFormatException e) {
                return null;
            }
            if (port < 1 || port > 65535) return null;
        }

        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) {
            if (uri.getRawQuery() == null && uri.getRawFragment() == null) {
                return "https://" + lowerAuthority + "/";
            }
            path = "/";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("https://").append(lowerAuthority).append(path);
        if (uri.getRawQuery() != null) sb.append('?').append(uri.getRawQuery());
        if (uri.getRawFragment() != null) sb.append('#').append(uri.getRawFragment());
        return sb.toString();
    }

    /** Normaliza para exibicao/armazenamento; entradas invalidas viram {@link #URL_DEFAULT}. */
    public static String normalizeUrl(String raw) {
        String canonical = canonicalizeHttps(raw);
        return canonical != null ? canonical : URL_DEFAULT;
    }

    /** Host normalizado de uma URL https canonica, ou string vazia. */
    public static String hostOf(String url) {
        String canonical = canonicalizeHttps(url);
        if (canonical == null) return "";
        try {
            String host = new URI(canonical).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (URISyntaxException e) {
            return "";
        }
    }

    /** Hosts de jogos do catalogo e seus subdominios ficam dentro do app. */
    public static boolean isGameHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("pokeidle.io") || h.endsWith(".pokeidle.io")
                || h.equals("valoridle.com.br") || h.endsWith(".valoridle.com.br");
    }

    /** true se host e igual ao host base ou subdominio dele (ex.: example.com / www.example.com). */
    public static boolean isSameSiteHost(String host, String baseHost) {
        if (host == null || baseHost == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        String b = baseHost.toLowerCase(Locale.ROOT);
        if (h.isEmpty() || b.isEmpty()) return false;
        return h.equals(b) || h.endsWith("." + b);
    }

    /**
     * Decide se uma navegacao deve permanecer na WebView da tela: hosts do catalogo
     * ou o mesmo site da URL configurada para a tela (inclusive subdominios).
     */
    public static boolean isAllowedInAppHost(String host, String paneUrl) {
        return isGameHost(host) || isSameSiteHost(host, hostOf(paneUrl));
    }

    /** true quando a URL nao corresponde a nenhum jogo do catalogo. */
    public static boolean isCustomUrl(String url) {
        String normalized = normalizeUrl(url);
        return !URL_POKEIDLE_IO.equals(normalized) && !URL_VALOR_IDLE.equals(normalized);
    }

    /**
     * Regras de origem para o script de standby em document-start: jogos do catalogo
     * (host e subdominios) e o site configurado na tela. Nunca devolve "*".
     */
    public static Set<String> originRulesFor(String paneUrl) {
        Set<String> rules = new LinkedHashSet<>();
        addOriginRules(rules, canonicalizeHttps(URL_POKEIDLE_IO));
        addOriginRules(rules, canonicalizeHttps(URL_VALOR_IDLE));
        String pane = canonicalizeHttps(paneUrl);
        if (pane != null) addOriginRules(rules, pane);
        return rules;
    }

    private static void addOriginRules(Set<String> rules, String canonicalUrl) {
        if (canonicalUrl == null) return;
        URI uri;
        try {
            uri = new URI(canonicalUrl);
        } catch (URISyntaxException e) {
            return;
        }
        String host = uri.getHost();
        if (host == null || host.isEmpty()) return;
        host = host.toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        String portSuffix = (port != -1 && port != 443) ? ":" + port : "";
        rules.add("https://" + host + portSuffix);
        if (host.contains(".") && !host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
            rules.add("https://*." + host + portSuffix);
        }
    }
}
