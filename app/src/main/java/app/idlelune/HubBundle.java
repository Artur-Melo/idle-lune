package app.idlelune;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Monta o bundle JavaScript injetado em document-start nas telas PokeIdle.
 * Estrutura: guarda de frame principal -> IIFE -> papel -> token (fallback) -> shim (primeiro
 * script de coreScripts, emitido sem embrulho) -> estilo com o CSS -> demais scripts de core
 * embrulhados -> scripts idle embrulhados em __ilReady (DOMContentLoaded).
 */
final class HubBundle {
    static final String ORIGIN_RULE = "https://pokeidle.io";
    static final String ORIGIN_RULE_WILDCARD = "https://*.pokeidle.io";

    /** Primeiro item e o hub-shim.js (emitido sem embrulho); os demais viram IIFE. */
    static final List<String> CORE_ASSETS = Collections.unmodifiableList(Arrays.asList(
            "hub-shim.js",
            "hook.js",
            "game.js",
            "ritmo.js",
            "engine.js",
            "geo.js",
            "ui.js",
            "auto.js",
            "items_db.js",
            "injected.js",
            "hub-boot.js"
    ));

    static final List<String> IDLE_ASSETS = Collections.unmodifiableList(Arrays.asList(
            "capture.js",
            "potencial.js",
            "rate.js",
            "mercado.js",
            "passe.js"
    ));

    static final List<String> CSS_ASSETS = Collections.unmodifiableList(Arrays.asList(
            "ui.css",
            "potencial.css",
            "rate.css"
    ));

    private static final class Parts {
        final String css;
        final List<String> core;
        final List<String> idle;

        Parts(String css, List<String> core, List<String> idle) {
            this.css = css;
            this.core = core;
            this.idle = idle;
        }
    }

    private static volatile Parts partsCache;
    private static volatile String baseCache;

    private HubBundle() {
    }

    static String assemble(String css, List<String> coreScripts, List<String> idleScripts,
                           String fallbackTokenOrNull) {
        String safeCss = css == null ? "" : css;
        List<String> core = coreScripts == null ? Collections.<String>emptyList() : coreScripts;
        List<String> idle = idleScripts == null ? Collections.<String>emptyList() : idleScripts;
        StringBuilder sb = new StringBuilder(safeCss.length() + 1024);
        sb.append("var __ilMain=false;try{__ilMain=(window.top===window);}catch(e){}if(__ilMain){(function(){\n");
        sb.append("'use strict';\n");
        sb.append("window.__ilHubRole='pane';\n");
        if (fallbackTokenOrNull != null) {
            sb.append("window.__ilHubToken=").append(HubJson.stringify(fallbackTokenOrNull)).append(";\n");
        }
        int coreStart = 0;
        if (!core.isEmpty()) {
            sb.append("// hub-shim.js (primeiro script, sem embrulho)\n");
            sb.append(core.get(0)).append("\n;\n");
            coreStart = 1;
        }
        sb.append("(function(){var s=document.createElement('style');s.textContent=")
                .append(HubJson.stringify(safeCss))
                .append(";(document.head||document.documentElement).appendChild(s);})();\n");
        sb.append("function __ilReady(fn){try{if(document.readyState==='loading'){")
                .append("document.addEventListener('DOMContentLoaded',function(){try{fn();}catch(e){")
                .append("console.error('[IdleLune Hub]',e);}},{once:true});}")
                .append("else{try{fn();}catch(e){console.error('[IdleLune Hub]',e);}}}catch(e){")
                .append("console.error('[IdleLune Hub]',e);}}\n");
        for (int i = coreStart; i < core.size(); i++) {
            if (i > coreStart) sb.append(';');
            sb.append("\n;(function(){\n").append(core.get(i)).append("\n})();\n");
        }
        for (int i = 0; i < idle.size(); i++) {
            sb.append("\n;(function(){ __ilReady(function(){\n")
                    .append(idle.get(i))
                    .append("\n}); })();\n");
        }
        sb.append("})();}\n");
        return sb.toString();
    }

    static synchronized String baseBundle(Context ctx) {
        String cached = baseCache;
        if (cached != null) return cached;
        Parts parts = loadParts(ctx);
        String built = assemble(parts.css, parts.core, parts.idle, null);
        baseCache = built;
        return built;
    }

    static String paneBundle(Context ctx, String fallbackTokenOrNull) {
        if (fallbackTokenOrNull == null || fallbackTokenOrNull.isEmpty()) {
            return baseBundle(ctx);
        }
        Parts parts;
        synchronized (HubBundle.class) {
            parts = partsCache;
            if (parts == null) {
                // baseBundle carrega e guarda partsCache
                baseBundle(ctx);
                parts = partsCache;
            }
        }
        if (parts == null) return "";
        return assemble(parts.css, parts.core, parts.idle, fallbackTokenOrNull);
    }

    private static synchronized Parts loadParts(Context ctx) {
        Parts existing = partsCache;
        if (existing != null) return existing;
        List<String> core = new ArrayList<>(CORE_ASSETS.size());
        for (String name : CORE_ASSETS) core.add(readAsset(ctx, name));
        List<String> idle = new ArrayList<>(IDLE_ASSETS.size());
        for (String name : IDLE_ASSETS) idle.add(readAsset(ctx, name));
        StringBuilder css = new StringBuilder();
        for (int i = 0; i < CSS_ASSETS.size(); i++) {
            if (i > 0) css.append('\n');
            css.append(readAsset(ctx, CSS_ASSETS.get(i)));
        }
        Parts created = new Parts(css.toString(), Collections.unmodifiableList(core),
                Collections.unmodifiableList(idle));
        partsCache = created;
        return created;
    }

    private static String readAsset(Context ctx, String name) {
        try (InputStream in = ctx.getAssets().open("hub/" + name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Asset do Hub ausente: hub/" + name, e);
        }
    }
}
