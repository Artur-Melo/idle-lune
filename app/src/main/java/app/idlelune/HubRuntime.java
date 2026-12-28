package app.idlelune;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Runtime do Hub (singleton do processo): mantem o HubStore persistido, registra a bridge
 * (WebMessageListener restrito as origens do PokeIdle/Cockpit, com fallback addJavascriptInterface
 * + token), despacha as operacoes pelo HubProtocol e entrega os broadcasts de onChanged.
 * Nunca toca WebView fora da thread principal.
 */
final class HubRuntime {
    private static final String TAG = "IdleLuneHub";
    private static final String BRIDGE_NAME = "IdleLuneHub";
    private static final String FALLBACK_NAME = "IdleLuneHubFallback";
    private static final String PANE_ORIGIN_RULE = "https://pokeidle.io";
    private static final String PANE_HOST = "pokeidle.io";
    private static final String COCKPIT_ORIGIN_RULE = "https://appassets.androidplatform.net";
    private static final String COCKPIT_HOST = "appassets.androidplatform.net";
    private static final String FORBIDDEN_REPLY = "{\"id\":null,\"ok\":false,\"error\":\"forbidden\"}";

    interface FileSaver {
        /** Salva o texto com o nome dado e devolve o caminho exibido, ou null em caso de falha. */
        String saveTextFile(String filename, String content);
    }

    interface HudListener {
        /** Aviso compacto vindo de uma tela (pane) do jogo. Sempre chamado na thread principal. */
        void onHud(int pane, String title, String message, String kind);
    }

    enum BridgeKind { WEB_MESSAGE, JS_INTERFACE, NONE }

    private static final class PaneEntry {
        final int index;
        final WebView webView;
        String url;
        String name;
        boolean active;

        PaneEntry(int index, WebView webView, String url, String name) {
            this.index = index;
            this.webView = webView;
            this.url = url == null ? "" : url;
            this.name = name == null ? "" : name;
        }
    }

    private static HubRuntime instance;

    private final HubPersistence persistence;
    private final HubStore store;
    private final Handler mainHandler;
    private final SecureRandom random = new SecureRandom();
    private final Object lock = new Object();

    private final TreeMap<Integer, PaneEntry> panes = new TreeMap<>();
    private final Map<Integer, String> fallbackTokens = new HashMap<>();
    private WebView cockpitView;
    private String cockpitFallbackToken;
    private BridgeKind paneBridgeKind = BridgeKind.NONE;
    private FileSaver fileSaver;
    private HudListener hudListener;
    private Runnable changeListener;
    private final HubProtocol.Host host = new RuntimeHost();

    private HubRuntime(Context appContext) {
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.persistence = HubPersistence.open(new File(appContext.getFilesDir(), "hub_storage.json"));
        this.store = persistence.store();
    }

    static synchronized HubRuntime get(Context ctx) {
        if (instance == null) {
            Context app = ctx.getApplicationContext();
            instance = new HubRuntime(app != null ? app : ctx);
        }
        return instance;
    }

    HubStore store() {
        return store;
    }

    HubPersistence persistence() {
        return persistence;
    }

    boolean isWebMessageSupported() {
        try {
            return WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER);
        } catch (Exception e) {
            return false;
        }
    }

    BridgeKind paneBridgeKind() {
        synchronized (lock) {
            if (panes.isEmpty()) return BridgeKind.NONE;
            return paneBridgeKind;
        }
    }

    String fallbackToken(int paneIndex) {
        synchronized (lock) {
            return fallbackTokens.get(paneIndex);
        }
    }

    String cockpitFallbackToken() {
        synchronized (lock) {
            return cockpitFallbackToken;
        }
    }

    // ------------------------------------------------------------------ bridge das telas

    @SuppressLint("RequiresFeature")
    void attachPane(WebView wv, int index, String url, String name) {
        if (wv == null) return;
        PaneEntry entry = new PaneEntry(index, wv, url, name);
        synchronized (lock) {
            PaneEntry old = panes.put(index, entry);
            if (old != null && old.webView != wv) {
                removeInterfaceQuietly(old.webView);
            }
            fallbackTokens.remove(index);
        }
        boolean webMessage = false;
        if (isWebMessageSupported()) {
            try {
                WebViewCompat.addWebMessageListener(wv, BRIDGE_NAME,
                        Collections.singleton(PANE_ORIGIN_RULE), paneListener(index));
                webMessage = true;
            } catch (Exception e) {
                Log.w(TAG, "WebMessageListener indisponivel na tela " + index + "; usando fallback", e);
            }
        }
        if (webMessage) {
            synchronized (lock) {
                paneBridgeKind = BridgeKind.WEB_MESSAGE;
            }
            return;
        }
        String token = newToken();
        try {
            removeInterfaceQuietly(wv);
            wv.addJavascriptInterface(new FallbackBridge(index, token), FALLBACK_NAME);
        } catch (Exception e) {
            Log.w(TAG, "Falha ao registrar fallback da bridge na tela " + index, e);
        }
        synchronized (lock) {
            fallbackTokens.put(index, token);
            paneBridgeKind = BridgeKind.JS_INTERFACE;
        }
    }

    void updatePane(int index, String url, String name, boolean active) {
        synchronized (lock) {
            PaneEntry e = panes.get(index);
            if (e == null) return;
            e.url = url == null ? "" : url;
            e.name = name == null ? "" : name;
            e.active = active;
        }
    }

    void setActivePane(int index) {
        synchronized (lock) {
            for (PaneEntry e : panes.values()) {
                e.active = e.index == index;
            }
        }
    }

    void setPaneName(int index, String name) {
        synchronized (lock) {
            PaneEntry e = panes.get(index);
            if (e != null) e.name = name == null ? "" : name;
        }
    }

    void removePane(int index) {
        WebView wv;
        synchronized (lock) {
            PaneEntry e = panes.remove(index);
            wv = e == null ? null : e.webView;
            fallbackTokens.remove(index);
            if (panes.isEmpty()) paneBridgeKind = BridgeKind.NONE;
        }
        if (wv != null) removeInterfaceQuietly(wv);
    }

    void detachAllPanes() {
        List<WebView> views = new ArrayList<>();
        synchronized (lock) {
            for (PaneEntry e : panes.values()) views.add(e.webView);
            panes.clear();
            fallbackTokens.clear();
            paneBridgeKind = BridgeKind.NONE;
        }
        for (WebView wv : views) removeInterfaceQuietly(wv);
    }

    @SuppressLint("RequiresFeature")
    void attachCockpit(WebView wv) {
        if (wv == null) return;
        synchronized (lock) {
            cockpitView = wv;
            cockpitFallbackToken = null;
        }
        boolean webMessage = false;
        if (isWebMessageSupported()) {
            try {
                WebViewCompat.addWebMessageListener(wv, BRIDGE_NAME,
                        Collections.singleton(COCKPIT_ORIGIN_RULE), cockpitListener());
                webMessage = true;
            } catch (Exception e) {
                Log.w(TAG, "WebMessageListener indisponivel no Cockpit; usando fallback", e);
            }
        }
        if (webMessage) return;
        String token = newToken();
        try {
            removeInterfaceQuietly(wv);
            wv.addJavascriptInterface(new FallbackBridge(-1, token), FALLBACK_NAME);
        } catch (Exception e) {
            Log.w(TAG, "Falha ao registrar fallback da bridge no Cockpit", e);
        }
        synchronized (lock) {
            cockpitFallbackToken = token;
        }
    }

    void detachCockpit(WebView wv) {
        List<WebView> toClean = null;
        synchronized (lock) {
            if (wv == null || cockpitView == wv) {
                if (cockpitView != null) toClean = Collections.singletonList(cockpitView);
                cockpitView = null;
                cockpitFallbackToken = null;
            }
        }
        if (toClean != null) {
            for (WebView v : toClean) removeInterfaceQuietly(v);
        }
    }

    void setFileSaver(FileSaver saver) {
        synchronized (lock) {
            fileSaver = saver;
        }
    }

    void clearFileSaver(FileSaver saver) {
        synchronized (lock) {
            if (fileSaver == saver) fileSaver = null;
        }
    }

    void setHudListener(HudListener listener) {
        synchronized (lock) {
            hudListener = listener;
        }
    }

    void clearHudListener(HudListener listener) {
        synchronized (lock) {
            if (hudListener == listener) hudListener = null;
        }
    }

    // ------------------------------------------------------------------ controles da aba Hub

    void setGlobal(Map<String, Object> items) {
        if (items == null) return;
        Map<String, Object> changes = store.setGlobal(items);
        broadcastChanges(null, changes);
    }

    void resetPasseProxima(int panesCount) {
        boolean any = false;
        for (int i = 0; i < panesCount; i++) {
            Map<String, Object> changes = store.set(i,
                    Collections.<String, Object>singletonMap("passe_proxima", (Long) 0L));
            if (broadcastChanges(Integer.valueOf(i), changes)) any = true;
        }
        if (any) notifyChange();
    }

    void setChangeListener(Runnable listener) {
        synchronized (lock) {
            changeListener = listener;
        }
    }

    void flush() {
        persistence.flush();
    }

    // ------------------------------------------------------------------ webmessage / fallback

    private WebViewCompat.WebMessageListener paneListener(final int index) {
        return new WebViewCompat.WebMessageListener() {
            @Override
            public void onPostMessage(WebView view, WebMessageCompat message, Uri sourceOrigin,
                                      boolean isMainFrame, JavaScriptReplyProxy replyProxy) {
                handleWebMessage(HubProtocol.Role.PANE, index, PANE_HOST, message, sourceOrigin,
                        isMainFrame, replyProxy);
            }
        };
    }

    private WebViewCompat.WebMessageListener cockpitListener() {
        return new WebViewCompat.WebMessageListener() {
            @Override
            public void onPostMessage(WebView view, WebMessageCompat message, Uri sourceOrigin,
                                      boolean isMainFrame, JavaScriptReplyProxy replyProxy) {
                handleWebMessage(HubProtocol.Role.COCKPIT, 0, COCKPIT_HOST, message, sourceOrigin,
                        isMainFrame, replyProxy);
            }
        };
    }

    private void handleWebMessage(HubProtocol.Role role, int index, String expectedHost,
                                  WebMessageCompat message, Uri sourceOrigin, boolean isMainFrame,
                                  JavaScriptReplyProxy replyProxy) {
        try {
            if (message == null || message.getType() != WebMessageCompat.TYPE_STRING) return;
            if (!isMainFrame) return;
            if (!originMatches(sourceOrigin, expectedHost)) {
                Log.w(TAG, "Mensagem ignorada: origem nao permitida (" + sourceOrigin + ")");
                return;
            }
            String data = message.getData();
            if (data == null) return;
            HubProtocol.Outcome out = HubProtocol.handle(store, role, index, data, host);
            if (replyProxy != null) {
                try {
                    replyProxy.postMessage(out.replyJson);
                } catch (Exception e) {
                    Log.w(TAG, "Falha ao responder WebMessage", e);
                }
            }
            broadcast(out);
        } catch (Exception e) {
            Log.w(TAG, "Falha ao tratar WebMessage", e);
        }
    }

    private static boolean originMatches(Uri origin, String expectedHost) {
        if (origin == null) return false;
        String scheme = origin.getScheme();
        String host = origin.getHost();
        int port = origin.getPort();
        if (scheme == null || !scheme.equalsIgnoreCase("https")) return false;
        if (host == null || !host.equalsIgnoreCase(expectedHost)) return false;
        return port == -1 || port == 443;
    }

    private static boolean tokenMatches(String expected, String provided) {
        if (expected == null || provided == null) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8));
    }

    private final class FallbackBridge {
        private final int paneIndex; // -1 = Cockpit
        private final String token;

        FallbackBridge(int paneIndex, String token) {
            this.paneIndex = paneIndex;
            this.token = token;
        }

        @JavascriptInterface
        public String post(String providedToken, String json) {
            try {
                if (!tokenMatches(token, providedToken)) return FORBIDDEN_REPLY;
                HubProtocol.Role role = paneIndex < 0 ? HubProtocol.Role.COCKPIT : HubProtocol.Role.PANE;
                int pane = paneIndex < 0 ? 0 : paneIndex;
                HubProtocol.Outcome out = HubProtocol.handle(store, role, pane, json, host);
                broadcast(out);
                return out.replyJson;
            } catch (Exception e) {
                Log.w(TAG, "Falha no fallback da bridge", e);
                return "{\"id\":null,\"ok\":false,\"error\":\"bad_request\"}";
            }
        }
    }

    private String newToken() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(32);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private void removeInterfaceQuietly(WebView wv) {
        if (wv == null) return;
        try {
            wv.removeJavascriptInterface(FALLBACK_NAME);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ broadcasts e Host

    private boolean broadcastChanges(Integer pane, Map<String, Object> changes) {
        if (changes == null || changes.isEmpty()) return false;
        LinkedHashMap<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : changes.entrySet()) {
            if (!(e.getValue() instanceof HubStore.Change)) continue;
            out.put(e.getKey(), ((HubStore.Change) e.getValue()).toMap());
        }
        if (out.isEmpty()) return false;
        broadcast(new HubProtocol.Outcome("{}",
                Collections.singletonList(new HubProtocol.Broadcast(pane, out)), true));
        return true;
    }

    private void broadcast(HubProtocol.Outcome out) {
        if (out == null || out.broadcasts == null || out.broadcasts.isEmpty()) return;
        for (final HubProtocol.Broadcast b : out.broadcasts) {
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("type", "storage");
            envelope.put("pane", b.pane);
            envelope.put("changes", b.changes);
            final String script = "window.__ilHub&&window.__ilHub.dispatchRaw("
                    + HubJs.stringLiteral(HubJson.stringify(envelope)) + ")";
            runOnMain(new Runnable() {
                @Override
                public void run() {
                    deliverBroadcast(b.pane, script);
                }
            });
        }
        notifyChange();
    }

    private void deliverBroadcast(Integer pane, String script) {
        List<WebView> targets = new ArrayList<>();
        synchronized (lock) {
            if (pane == null) {
                for (PaneEntry e : panes.values()) targets.add(e.webView);
            } else {
                PaneEntry e = panes.get(pane);
                if (e != null) targets.add(e.webView);
            }
            if (cockpitView != null) targets.add(cockpitView);
        }
        for (WebView wv : targets) {
            try {
                wv.evaluateJavascript(script, null);
            } catch (Exception ignored) {
            }
        }
    }

    private void notifyChange() {
        final Runnable listener;
        synchronized (lock) {
            listener = changeListener;
        }
        if (listener == null) return;
        runOnMain(listener);
    }

    private void runOnMain(Runnable action) {
        if (action == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try {
                action.run();
            } catch (Exception e) {
                Log.w(TAG, "Falha na thread principal", e);
            }
            return;
        }
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    action.run();
                } catch (Exception e) {
                    Log.w(TAG, "Falha na thread principal", e);
                }
            }
        });
    }

    private final class RuntimeHost implements HubProtocol.Host {
        @Override
        public Map<String, Object> runtimeMessage(HubProtocol.Role role, int pane,
                                                  Map<String, Object> message) {
            // OPEN_COCKPIT e no-op: o Cockpit abre pelo botao nativo da aba Hub.
            return Collections.<String, Object>singletonMap("ok", Boolean.TRUE);
        }

        @Override
        public List<Map<String, Object>> tabsQuery() {
            List<Map<String, Object>> out = new ArrayList<>();
            synchronized (lock) {
                for (PaneEntry e : panes.values()) {
                    if (e.webView == null) continue;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", (Long) (long) e.index);
                    m.put("url", e.url);
                    m.put("active", e.active);
                    m.put("title", e.name);
                    out.add(m);
                }
            }
            return out;
        }

        @Override
        public boolean tabsSendMessage(int tabId, Map<String, Object> message) {
            final WebView target;
            synchronized (lock) {
                PaneEntry e = panes.get(tabId);
                target = e == null ? null : e.webView;
            }
            if (target == null) return false;
            String json = HubJson.stringify(message);
            final String script = "(function(){try{if(!window.__ilHub||typeof window.__ilHub"
                    + ".dispatchRawRuntimeMessage!=='function')return null;return window.__ilHub"
                    + ".dispatchRawRuntimeMessage(" + HubJs.stringLiteral(json)
                    + ");}catch(e){return null;}})()";
            runOnMain(new Runnable() {
                @Override
                public void run() {
                    try {
                        target.evaluateJavascript(script, null);
                    } catch (Exception ignored) {
                    }
                }
            });
            return true;
        }

        @Override
        public String saveTextFile(String filename, String content) {
            final FileSaver saver;
            synchronized (lock) {
                saver = fileSaver;
            }
            if (saver == null) return null;
            try {
                return saver.saveTextFile(filename, content);
            } catch (Exception e) {
                Log.w(TAG, "Falha ao salvar arquivo do Cockpit", e);
                return null;
            }
        }

        @Override
        public void notify(final int pane, final String title, final String message, final String kind) {
            final HudListener listener;
            synchronized (lock) {
                listener = hudListener;
            }
            if (listener == null) return;
            runOnMain(new Runnable() {
                @Override
                public void run() {
                    try {
                        listener.onHud(pane, title, message, kind);
                    } catch (Exception e) {
                        Log.w(TAG, "Falha ao exibir aviso do Sniper", e);
                    }
                }
            });
        }
    }
}
