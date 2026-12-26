package app.idlelune;

/** Modos de desempenho: fps da tela ativa, passo da espera e intervalo do pump nativo. */
public enum PerfMode {
    ECO("eco", 15, 1000, 800),
    BALANCED("balanced", 30, 500, 400),
    PERFORMANCE("performance", 60, 333, 250);

    public final String key;
    public final int activeFps;
    public final int standbyStepMs;
    public final int pumpIntervalMs;

    PerfMode(String key, int activeFps, int standbyStepMs, int pumpIntervalMs) {
        this.key = key;
        this.activeFps = activeFps;
        this.standbyStepMs = standbyStepMs;
        this.pumpIntervalMs = pumpIntervalMs;
    }

    public static PerfMode fromKey(String key) {
        if (key != null) {
            for (PerfMode m : values()) {
                if (m.key.equals(key)) return m;
            }
        }
        return BALANCED;
    }
}
