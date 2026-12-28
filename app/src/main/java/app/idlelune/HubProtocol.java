package app.idlelune;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Protocolo JSON da bridge do Hub: roteia as operacoes da extensao portada para o HubStore
 * e para o Host (runtime, tabs, exportacao de arquivo), aplicando ACL por papel
 * (PANE = tela do jogo; COCKPIT = tela de controle). Nunca lanca excecao para fora.
 */
final class HubProtocol {
    static final int MAX_REQUEST_CHARS = 4 * 1024 * 1024;
    static final int MAX_CONTENT_CHARS = 4 * 1024 * 1024;

    enum Role { PANE, COCKPIT }

    static final class Broadcast {
        final Integer pane;
        final LinkedHashMap<String, Object> changes;

        Broadcast(Integer pane, LinkedHashMap<String, Object> changes) {
            this.pane = pane;
            this.changes = changes;
        }
    }

    static final class Outcome {
        final String replyJson;
        final List<Broadcast> broadcasts;
        final boolean changed;

        Outcome(String replyJson, List<Broadcast> broadcasts, boolean changed) {
            this.replyJson = replyJson;
            this.broadcasts = broadcasts;
            this.changed = changed;
        }
    }

    interface Host {
        Map<String, Object> runtimeMessage(Role role, int pane, Map<String, Object> message);

        List<Map<String, Object>> tabsQuery();

        boolean tabsSendMessage(int tabId, Map<String, Object> message);

        String saveTextFile(String filename, String content);

        /** Aviso compacto do Sniper/extensao para a tela ativa do app (pane = indice da tela). */
        void notify(int pane, String title, String message, String kind);
    }

    private HubProtocol() {
    }

    static Outcome handle(HubStore store, Role role, int pane, String rawRequest, Host host) {
        if (rawRequest == null) return error(null, "bad_json");
        if (rawRequest.length() > MAX_REQUEST_CHARS) return error(null, "too_large");
        Object parsed;
        try {
            parsed = HubJson.parse(rawRequest);
        } catch (Exception e) {
            return error(null, "bad_json");
        }
        if (!(parsed instanceof Map)) return error(null, "bad_json");
        Map<?, ?> req = (Map<?, ?>) parsed;
        Object id = normalizeId(req.get("id"));
        Object opObj = req.get("op");
        if (!(opObj instanceof String) || ((String) opObj).isEmpty()) {
            return error(id, "bad_request");
        }
        String op = (String) opObj;
        if (role == null) role = Role.PANE;

        int bucket = pane;
        if (role == Role.COCKPIT) {
            if (req.containsKey("pane") && req.get("pane") != null) {
                Integer resolved = paneIndex(req.get("pane"));
                if (resolved == null) return error(id, "bad_request");
                bucket = resolved;
            }
        }

        try {
            switch (op) {
                case "storage.get":
                    return handleStorageGet(store, bucket, id, req);
                case "storage.set":
                    return handleStorageSet(store, bucket, id, req);
                case "storage.remove":
                    return handleStorageRemove(store, role, bucket, id, req);
                case "storage.clear":
                    return handleStorageClear(store, bucket, id);
                case "runtime.sendMessage":
                    return handleRuntimeMessage(role, bucket, id, req, host);
                case "tabs.query":
                    if (role != Role.COCKPIT) return error(id, "forbidden");
                    return ok(id, host == null ? new ArrayList<>() : host.tabsQuery());
                case "tabs.sendMessage":
                    return handleTabsSendMessage(role, id, req, host);
                case "sniper.ruleBought":
                    return handleRuleBought(store, id, req);
                case "cockpit.saveTextFile":
                    return handleSaveTextFile(role, id, req, host);
                case "cockpit.setPane":
                    return handleSetPane(role, id, req);
                case "ui.notify":
                    return handleUiNotify(role, bucket, id, req, host);
                case "ping":
                    Map<String, Object> pong = new LinkedHashMap<>();
                    pong.put("role", role == Role.COCKPIT ? "cockpit" : "pane");
                    pong.put("pane", (long) bucket);
                    pong.put("version", 1L);
                    return ok(id, pong);
                default:
                    return error(id, "unknown_op");
            }
        } catch (Exception e) {
            return error(id, "bad_request");
        }
    }

    private static Object normalizeId(Object id) {
        if (id instanceof String || id instanceof Number) return id;
        return null;
    }

    private static Integer paneIndex(Object value) {
        if (!(value instanceof Number)) return null;
        Long l = HubJson.integralLong(value);
        if (l == null) return null;
        if (l < 0 || l > 255) return null;
        return l.intValue();
    }

    private static Outcome ok(Object id, Object result) {
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("id", id);
        reply.put("ok", Boolean.TRUE);
        reply.put("result", result == null ? Collections.emptyMap() : result);
        return new Outcome(HubJson.stringify(reply), Collections.emptyList(), false);
    }

    private static Outcome ok(Object id, Object result, List<Broadcast> broadcasts) {
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("id", id);
        reply.put("ok", Boolean.TRUE);
        reply.put("result", result == null ? Collections.emptyMap() : result);
        return new Outcome(HubJson.stringify(reply), broadcasts, !broadcasts.isEmpty());
    }

    private static Outcome error(Object id, String code) {
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("id", id);
        reply.put("ok", Boolean.FALSE);
        reply.put("error", code);
        return new Outcome(HubJson.stringify(reply), Collections.emptyList(), false);
    }

    private static Outcome handleStorageGet(HubStore store, int bucket, Object id, Map<?, ?> req) {
        // O shim manda objeto de defaults no campo "defaults"; "keys" aceita qualquer forma.
        Object keys = req.containsKey("keys") ? req.get("keys") : req.get("defaults");
        return ok(id, store.get(bucket, keys));
    }

    private static Map<String, Object> stringKeyMap(Object obj) {
        if (!(obj instanceof Map)) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) obj).entrySet()) {
            out.put(String.valueOf(e.getKey()), e.getValue());
        }
        return out;
    }

    private static List<Broadcast> splitChanges(Map<String, Object> changes, int bucket) {
        LinkedHashMap<String, Object> globals = new LinkedHashMap<>();
        LinkedHashMap<String, Object> paneChanges = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : changes.entrySet()) {
            if (!(e.getValue() instanceof HubStore.Change)) continue;
            HubStore.Change ch = (HubStore.Change) e.getValue();
            if (HubStore.isPaneKey(e.getKey())) {
                paneChanges.put(e.getKey(), ch.toMap());
            } else {
                globals.put(e.getKey(), ch.toMap());
            }
        }
        List<Broadcast> out = new ArrayList<>(2);
        if (!globals.isEmpty()) out.add(new Broadcast(null, globals));
        if (!paneChanges.isEmpty()) out.add(new Broadcast((Integer) bucket, paneChanges));
        return out;
    }

    private static Outcome handleStorageSet(HubStore store, int bucket, Object id, Map<?, ?> req) {
        Map<String, Object> items = stringKeyMap(req.get("items"));
        if (items == null) return error(id, "bad_request");
        Map<String, Object> changes = store.set(bucket, items);
        List<Broadcast> broadcasts = splitChanges(changes, bucket);
        return ok(id, Collections.emptyMap(), broadcasts);
    }

    private static Outcome handleStorageRemove(HubStore store, Role role, int bucket, Object id,
                                               Map<?, ?> req) {
        Object keys = req.get("keys");
        Map<String, Object> changes = store.remove(bucket, keys, role == Role.COCKPIT);
        List<Broadcast> broadcasts = splitChanges(changes, bucket);
        return ok(id, Collections.emptyMap(), broadcasts);
    }

    private static Outcome handleStorageClear(HubStore store, int bucket, Object id) {
        Map<String, Object> changes = store.clear(bucket);
        List<Broadcast> broadcasts = splitChanges(changes, bucket);
        return ok(id, Collections.emptyMap(), broadcasts);
    }

    private static Outcome handleRuntimeMessage(Role role, int bucket, Object id, Map<?, ?> req,
                                                Host host) {
        Map<String, Object> message = stringKeyMap(req.get("message"));
        if (message == null) return error(id, "bad_request");
        Object action = message.get("action");
        if (!(action instanceof String) || !"OPEN_COCKPIT".equals(action)) {
            return error(id, "unsupported_action");
        }
        Map<String, Object> result = host == null ? null : host.runtimeMessage(role, bucket, message);
        if (result == null) result = Collections.singletonMap("ok", Boolean.TRUE);
        return ok(id, result);
    }

    private static Outcome handleTabsSendMessage(Role role, Object id, Map<?, ?> req, Host host) {
        if (role != Role.COCKPIT) return error(id, "forbidden");
        Object rawTab = req.get("tabId");
        Integer tabId = paneIndex(rawTab);
        if (tabId == null) return error(id, "bad_request");
        Map<String, Object> message = stringKeyMap(req.get("message"));
        if (message == null) return error(id, "bad_request");
        boolean delivered = host != null && host.tabsSendMessage(tabId, message);
        if (!delivered) return error(id, "tab_not_found");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", Boolean.TRUE);
        return ok(id, result);
    }

    private static Outcome handleRuleBought(HubStore store, Object id, Map<?, ?> req) {
        Object rawRule = req.get("ruleId");
        String ruleId;
        if (rawRule instanceof String) {
            ruleId = (String) rawRule;
        } else if (rawRule instanceof Number) {
            Long l = HubJson.integralLong(rawRule);
            if (l != null) ruleId = Long.toString(l);
            else ruleId = String.valueOf(rawRule);
        } else {
            return error(id, "bad_request");
        }
        int qty = 1;
        if (req.containsKey("qty") && req.get("qty") != null) {
            Object rawQty = req.get("qty");
            if (!(rawQty instanceof Number)) return error(id, "bad_request");
            Long l = HubJson.integralLong(rawQty);
            if (l == null || l < 1 || l > 1000) return error(id, "bad_request");
            qty = l.intValue();
        }
        Map<String, Object> changes = store.ruleBought(ruleId, qty);
        List<Broadcast> broadcasts = splitChanges(changes, 0);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("changed", !broadcasts.isEmpty());
        return ok(id, result, broadcasts);
    }

    private static Outcome handleSaveTextFile(Role role, Object id, Map<?, ?> req, Host host) {
        if (role != Role.COCKPIT) return error(id, "forbidden");
        Object rawName = req.get("filename");
        Object rawContent = req.get("content");
        if (!(rawName instanceof String) || !(rawContent instanceof String)) {
            return error(id, "bad_request");
        }
        String content = (String) rawContent;
        if (content.length() > MAX_CONTENT_CHARS) return error(id, "too_large");
        String filename = sanitizeFilename((String) rawName);
        String path = host == null ? null : host.saveTextFile(filename, content);
        if (path == null) return error(id, "save_failed");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("path", path);
        return ok(id, result);
    }

    static String sanitizeFilename(String raw) {
        String name = raw == null ? "" : raw;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-';
            sb.append(ok ? c : '_');
        }
        name = sb.toString();
        if (name.length() > 80) name = name.substring(0, 80);
        while (name.endsWith(".")) name = name.substring(0, name.length() - 1);
        boolean allDots = !name.isEmpty();
        for (int i = 0; i < name.length(); i++) {
            if (name.charAt(i) != '.') {
                allDots = false;
                break;
            }
        }
        if (name.isEmpty() || allDots) name = "config.json";
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) {
            if (name.length() + 5 > 80) {
                name = name.substring(0, 75);
                while (name.endsWith(".")) name = name.substring(0, name.length() - 1);
            }
            name = name + ".json";
        }
        return name;
    }

    static final int MAX_NOTIFY_TITLE = 80;
    static final int MAX_NOTIFY_MESSAGE = 240;

    private static Outcome handleUiNotify(Role role, int bucket, Object id, Map<?, ?> req, Host host) {
        if (role != Role.PANE) return error(id, "forbidden");
        Object rawTitle = req.get("title");
        Object rawMessage = req.get("message");
        if (!(rawTitle instanceof String) || !(rawMessage instanceof String)) {
            return error(id, "bad_request");
        }
        String title = sanitizeNotifyText((String) rawTitle, MAX_NOTIFY_TITLE);
        String message = sanitizeNotifyText((String) rawMessage, MAX_NOTIFY_MESSAGE);
        if (title.isEmpty() && message.isEmpty()) return error(id, "bad_request");
        String kind = normalizeNotifyKind(req.get("kind"));
        if (host != null) host.notify(bucket, title, message, kind);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("shown", Boolean.TRUE);
        return ok(id, result);
    }

    /** Uma linha so, sem controles, com espacos colapsados e tamanho limitado. */
    static String sanitizeNotifyText(String raw, int maxChars) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxChars));
        boolean pendingSpace = false;
        for (int i = 0; i < raw.length() && sb.length() < maxChars; i++) {
            char c = raw.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                if (sb.length() > 0) pendingSpace = true;
                continue;
            }
            if (pendingSpace && sb.length() + 1 < maxChars) sb.append(' ');
            pendingSpace = false;
            sb.append(c);
        }
        return sb.toString().trim();
    }

    static String normalizeNotifyKind(Object raw) {
        String k = raw instanceof String ? ((String) raw).trim().toLowerCase(java.util.Locale.ROOT) : "";
        switch (k) {
            case "success":
            case "confirmed":
                return "success";
            case "shiny":
                return "shiny";
            case "warning":
            case "slot_limit":
            case "scheduled":
                return "warning";
            case "error":
            case "rejected":
                return "error";
            default:
                return "info";
        }
    }

    private static Outcome handleSetPane(Role role, Object id, Map<?, ?> req) {
        if (role != Role.COCKPIT) return error(id, "forbidden");
        Integer p = paneIndex(req.get("pane"));
        if (p == null) return error(id, "bad_request");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pane", (long) p.intValue());
        return ok(id, result);
    }
}
