package app.idlelune;

/** Regras puras do vigia automatico: backoff, deteccao de travamento e tempos. */
public final class WatchdogPolicy {
    public static final long RETRY_BASE_MS = 5_000L;
    public static final long RETRY_MAX_MS = 120_000L;
    public static final int STALL_PROBES = 3;
    public static final long PROBE_INTERVAL_MS = 4_000L;
    public static final long PROBE_TIMEOUT_MS = 12_000L;
    public static final long LOAD_TIMEOUT_MS = 45_000L;
    public static final long WATCHDOG_TICK_MS = 1_000L;
    public static final long ALERT_COOLDOWN_MS = 15L * 60L * 1000L;
    public static final long TEMP_ALERT_COOLDOWN_MS = 30L * 60L * 1000L;
    public static final int CRASH_WINDOW = 3;
    public static final long CRASH_WINDOW_MS = 60_000L;

    private WatchdogPolicy() {
    }

    /** 5 s, 10 s, 20 s, 40 s, 80 s, 120 s, 120 s... */
    public static long retryDelayMs(int failures) {
        if (failures <= 0) return RETRY_BASE_MS;
        int shift = Math.min(failures - 1, 5);
        return Math.min(RETRY_BASE_MS << shift, RETRY_MAX_MS);
    }

    /**
     * Conta quantas sondagens seguidas a pagina tinha quadros pendentes mas nao entregou
     * nenhum quadro novo. Sem quadros pendentes nao ha como afirmar travamento (o jogo pode
     * estar ocioso), entao o contador zera.
     */
    public static int nextStallCount(int previousFrames, int currentFrames, int pendingFrames,
                                     int stallCount) {
        if (pendingFrames <= 0) return 0;
        if (previousFrames >= 0 && currentFrames <= previousFrames) return stallCount + 1;
        return 0;
    }

    public static boolean isStalled(int stallCount) {
        return stallCount >= STALL_PROBES;
    }

    public static boolean isLoadTimedOut(long now, long loadStartedAt) {
        return loadStartedAt > 0 && now - loadStartedAt >= LOAD_TIMEOUT_MS;
    }

    public static long remainingSeconds(long now, long deadline) {
        long left = deadline - now;
        if (left <= 0) return 0L;
        return (left + 999L) / 1000L;
    }
}
