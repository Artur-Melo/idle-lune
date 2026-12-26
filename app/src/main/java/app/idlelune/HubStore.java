package app.idlelune;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Armazenamento central do Hub: globais compartilhados + um bucket por tela.
 * Escritas sao serializadas por synchronized; o callback onDirty e chamado FORA da trava
 * (apenas sinaliza que ha dados pendentes para o HubPersistence gravar).
 */
final class HubStore {
    static final int VERSION = 1;

    static final class Change {
        final Object oldValue;
        final Object newValue;

        Change(Object oldValue, Object newValue) {
            this.oldValue = oldValue;
            this.newValue = newValue;
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("oldValue", oldValue);
            m.put("newValue", newValue);
            return m;
        }
    }

    /** Chaves cujo valor e da conta (isoladas em panes["indice"]). */
    private static final Set<String> PANE_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "rotom_player_gold",
            "rotom_player_orbs",
            "rotom_player_diamonds",
            "rotom_player_vip",
            "rotom_my_listings",
            "rotom_sniper_logs",
            "passe_ultimo",
            "passe_proxima",
            "passe_status"
    )));

    private final Map<String, Object> global = new LinkedHashMap<>();
    private final Map<Integer, Map<String, Object>> panes = new LinkedHashMap<>();
    private final Runnable onDirty;

    HubStore(Map<String, Object> global, Map<Integer, Map<String, Object>> panes, Runnable onDirty) {
        this.onDirty = onDirty;
        if (global != null) {
            for (Map.Entry<String, Object> e : global.entrySet()) {
                if (enforcedGlobal(e.getKey())) {
                    this.global.put(e.getKey(), HubJson.copy(e.getValue()));
                }
            }
        }
        if (panes != null) {
            for (Map.Entry<Integer, Map<String, Object>> e : panes.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                Map<String, Object> bucket = new LinkedHashMap<>();
                for (Map.Entry<String, Object> kv : e.getValue().entrySet()) {
                    if (enforcedPane(kv.getKey())) {
                        bucket.put(kv.getKey(), HubJson.copy(kv.getValue()));
                    }
                }
                if (!bucket.isEmpty()) this.panes.put(e.getKey(), bucket);
            }
        }
    }

    static HubStore empty(Runnable onDirty) {
        return new HubStore(null, null, onDirty);
    }

    static HubStore fromJson(String json, Runnable onDirty) {
        Object rootObj = HubJson.parse(json);
        if (!(rootObj instanceof Map)) throw new IllegalArgumentException("Raiz do HubStore nao e objeto");
        Map<?, ?> root = (Map<?, ?>) rootObj;
        Object versionObj = root.get("version");
        if (versionObj != null) {
            Long v = HubJson.integralLong(versionObj);
            if (v == null || v.longValue() != VERSION) {
                throw new IllegalArgumentException("Versao do HubStore desconhecida: " + versionObj);
            }
        }
        Map<String, Object> g = new LinkedHashMap<>();
        Object gObj = root.get("global");
        if (gObj instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) gObj).entrySet()) {
                g.put(String.valueOf(e.getKey()), e.getValue());
            }
        }
        Map<Integer, Map<String, Object>> p = new LinkedHashMap<>();
        Object pObj = root.get("panes");
        if (pObj instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) pObj).entrySet()) {
                int idx;
                try {
                    idx = Integer.parseInt(String.valueOf(e.getKey()));
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("Indice de tela invalido: " + e.getKey());
                }
                if (!(e.getValue() instanceof Map)) {
                    throw new IllegalArgumentException("Bucket de tela invalido: " + idx);
                }
                Map<String, Object> bucket = new LinkedHashMap<>();
                for (Map.Entry<?, ?> kv : ((Map<?, ?>) e.getValue()).entrySet()) {
                    bucket.put(String.valueOf(kv.getKey()), kv.getValue());
                }
                p.put(idx, bucket);
            }
        }
        return new HubStore(g, p, onDirty);
    }

    synchronized String toJson() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", (long) VERSION);
        Map<String, Object> g = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : global.entrySet()) {
            g.put(e.getKey(), HubJson.copy(e.getValue()));
        }
        root.put("global", g);
        Map<String, Object> p = new LinkedHashMap<>();
        for (Map.Entry<Integer, Map<String, Object>> e : panes.entrySet()) {
            Map<String, Object> bucket = new LinkedHashMap<>();
            for (Map.Entry<String, Object> kv : e.getValue().entrySet()) {
                bucket.put(kv.getKey(), HubJson.copy(kv.getValue()));
            }
            p.put(String.valueOf(e.getKey()), bucket);
        }
        root.put("panes", p);
        return HubJson.stringify(root);
    }

    static boolean isAllowedKey(String key) {
        if (key == null || key.isEmpty()) return false;
        return "enabled".equals(key)
                || "intervalMs".equals(key)
                || key.startsWith("rotom_")
                || key.startsWith("pip_")
                || key.startsWith("hub_")
                || key.startsWith("passe_");
    }

    static boolean isPaneKey(String key) {
        return key != null && PANE_KEYS.contains(key);
    }

    private static boolean enforcedGlobal(String key) {
        return isAllowedKey(key) && !isPaneKey(key);
    }

    private static boolean enforcedPane(String key) {
        return isAllowedKey(key) && isPaneKey(key);
    }

    /** Leitura no estilo chrome.storage.local.get: null tudo; string; lista; objeto de defaults. */
    Map<String, Object> get(int pane, Object keys) {
        synchronized (this) {
            Map<String, Object> out = new LinkedHashMap<>();
            Map<String, Object> bucket = panes.get(pane);
            if (keys == null) {
                for (Map.Entry<String, Object> e : global.entrySet()) {
                    out.put(e.getKey(), HubJson.copy(e.getValue()));
                }
                if (bucket != null) {
                    for (Map.Entry<String, Object> e : bucket.entrySet()) {
                        out.put(e.getKey(), HubJson.copy(e.getValue()));
                    }
                }
                return out;
            }
            if (keys instanceof String) {
                putIfPresent(out, (String) keys, bucket);
                return out;
            }
            if (keys instanceof List) {
                for (Object item : (List<?>) keys) {
                    if (item instanceof String) putIfPresent(out, (String) item, bucket);
                }
                return out;
            }
            if (keys instanceof Map) {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) keys).entrySet()) {
                    String k = String.valueOf(e.getKey());
                    putIfPresent(out, k, bucket);
                    if (!out.containsKey(k)) out.put(k, HubJson.copy(e.getValue()));
                }
                return out;
            }
            return out;
        }
    }

    private void putIfPresent(Map<String, Object> out, String key, Map<String, Object> bucket) {
        if (bucket != null && bucket.containsKey(key)) {
            out.put(key, HubJson.copy(bucket.get(key)));
        } else if (global.containsKey(key)) {
            out.put(key, HubJson.copy(global.get(key)));
        }
    }

    synchronized Map<String, Object> getPaneOnly(int pane) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> bucket = panes.get(pane);
        if (bucket != null) {
            for (Map.Entry<String, Object> e : bucket.entrySet()) {
                out.put(e.getKey(), HubJson.copy(e.getValue()));
            }
        }
        return out;
    }

    synchronized Map<String, Object> getGlobal() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : global.entrySet()) {
            out.put(e.getKey(), HubJson.copy(e.getValue()));
        }
        return out;
    }

    Map<String, Object> set(int pane, Map<String, Object> items) {
        Map<String, Object> changes;
        synchronized (this) {
            changes = setLocked(pane, items, false);
        }
        if (!changes.isEmpty()) notifyDirty();
        return changes;
    }

    Map<String, Object> setGlobal(Map<String, Object> items) {
        Map<String, Object> changes;
        synchronized (this) {
            changes = setLocked(0, items, true);
        }
        if (!changes.isEmpty()) notifyDirty();
        return changes;
    }

    private LinkedHashMap<String, Object> setLocked(int pane, Map<String, Object> items, boolean globalOnly) {
        LinkedHashMap<String, Object> changes = new LinkedHashMap<>();
        if (items == null) return changes;
        for (Map.Entry<String, Object> e : items.entrySet()) {
            String key = e.getKey();
            if (!isAllowedKey(key)) continue;
            boolean paneKey = isPaneKey(key);
            if (globalOnly && paneKey) continue;
            Object newValue = e.getValue();
            Map<String, Object> target;
            if (paneKey) {
                target = panes.get(pane);
                if (target == null) {
                    if (newValue == null) continue;
                    target = new LinkedHashMap<>();
                    panes.put(pane, target);
                }
            } else {
                target = global;
            }
            if (newValue == null) {
                if (!target.containsKey(key)) continue;
                Object old = target.remove(key);
                changes.put(key, new HubStore.Change(HubJson.copy(old), null));
            } else {
                Object norm = HubJson.copy(newValue);
                Object old = target.get(key);
                if (HubJson.same(old, norm) && target.containsKey(key)) continue;
                target.put(key, norm);
                changes.put(key, new HubStore.Change(HubJson.copy(old), HubJson.copy(norm)));
            }
        }
        pruneEmptyBucketsLocked();
        return changes;
    }

    Map<String, Object> remove(int pane, Object keys, boolean globalAllowed) {
        Map<String, Object> changes;
        synchronized (this) {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            Map<String, Object> bucket = panes.get(pane);
            List<String> targets = new ArrayList<>();
            if (keys == null) {
                if (bucket != null) targets.addAll(bucket.keySet());
                if (globalAllowed) targets.addAll(global.keySet());
            } else if (keys instanceof String) {
                targets.add((String) keys);
            } else if (keys instanceof List) {
                for (Object item : (List<?>) keys) {
                    if (item instanceof String) targets.add((String) item);
                }
            } else if (keys instanceof Map) {
                for (Object k : ((Map<?, ?>) keys).keySet()) targets.add(String.valueOf(k));
            }
            for (String key : targets) {
                if (!isAllowedKey(key)) continue;
                if (isPaneKey(key)) {
                    if (bucket == null || !bucket.containsKey(key)) continue;
                    Object old = bucket.remove(key);
                    out.put(key, new Change(HubJson.copy(old), null));
                } else if (globalAllowed && global.containsKey(key)) {
                    Object old = global.remove(key);
                    out.put(key, new Change(HubJson.copy(old), null));
                }
            }
            pruneEmptyBucketsLocked();
            changes = out;
        }
        if (!changes.isEmpty()) notifyDirty();
        return changes;
    }

    Map<String, Object> clear(int pane) {
        Map<String, Object> changes;
        synchronized (this) {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            Map<String, Object> bucket = panes.remove(pane);
            if (bucket != null) {
                for (Map.Entry<String, Object> e : bucket.entrySet()) {
                    out.put(e.getKey(), new Change(HubJson.copy(e.getValue()), null));
                }
            }
            changes = out;
        }
        if (!changes.isEmpty()) notifyDirty();
        return changes;
    }

    /** Incremento atomico de totalBought da regra (duas telas comprando nao perdem incremento). */
    Map<String, Object> ruleBought(String ruleId, int qty) {
        Map<String, Object> changes;
        synchronized (this) {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            if (qty <= 0) qty = 1;
            Object raw = global.get("rotom_sniper_rules");
            if (ruleId != null && raw instanceof List) {
                String wanted = canonicalId(ruleId);
                List<?> rules = (List<?>) raw;
                List<Object> updated = new ArrayList<>(rules.size());
                boolean changed = false;
                for (Object item : rules) {
                    if (item instanceof Map) {
                        Map<?, ?> rm = (Map<?, ?>) item;
                        if (wanted.equals(canonicalId(rm.get("id")))) {
                            Map<String, Object> copy = new LinkedHashMap<>();
                            for (Map.Entry<?, ?> e : rm.entrySet()) {
                                copy.put(String.valueOf(e.getKey()), HubJson.copy(e.getValue()));
                            }
                            Long current = HubJson.integralLong(copy.get("totalBought"));
                            long base = current == null ? 0L : current.longValue();
                            copy.put("totalBought", base + qty);
                            updated.add(copy);
                            changed = true;
                            continue;
                        }
                    }
                    updated.add(HubJson.copy(item));
                }
                if (changed) {
                    Object old = HubJson.copy(raw);
                    global.put("rotom_sniper_rules", updated);
                    out.put("rotom_sniper_rules", new Change(old, HubJson.copy(updated)));
                }
            }
            changes = out;
        }
        if (!changes.isEmpty()) notifyDirty();
        return changes;
    }

    private static String canonicalId(Object id) {
        if (id == null) return "";
        if (id instanceof String) {
            String s = ((String) id).trim();
            try {
                return Long.toString(Long.parseLong(s));
            } catch (NumberFormatException ignored) {
                try {
                    double d = Double.parseDouble(s);
                    if (!Double.isNaN(d) && !Double.isInfinite(d) && d == Math.rint(d)
                            && Math.abs(d) <= 9.007199254740992E15) {
                        return Long.toString((long) d);
                    }
                } catch (NumberFormatException ignored2) {
                }
            }
            return s;
        }
        Long l = HubJson.integralLong(id);
        if (l != null) return Long.toString(l);
        return String.valueOf(id);
    }

    private void pruneEmptyBucketsLocked() {
        List<Integer> empty = null;
        for (Map.Entry<Integer, Map<String, Object>> e : panes.entrySet()) {
            if (e.getValue().isEmpty()) {
                if (empty == null) empty = new ArrayList<>();
                empty.add(e.getKey());
            }
        }
        if (empty != null) {
            for (Integer idx : empty) panes.remove(idx);
        }
    }

    private void notifyDirty() {
        if (onDirty != null) onDirty.run();
    }
}
