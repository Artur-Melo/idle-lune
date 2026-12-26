package app.idlelune;

/** Limiares puros dos alertas de saude (sem dependencias do Android). */
public final class HealthRules {
    /** 43,0 C de temperatura da bateria. */
    public static final int HOT_TEMP_TENTHS_C = 430;
    /** PowerManager.THERMAL_STATUS_SEVERE. */
    public static final int THERMAL_SEVERE = 3;
    /** Tres verificacoes seguidas (a cada 10 s) na tomada sem carregar. */
    public static final int CHARGE_STALL_CHECKS = 3;

    private HealthRules() {
    }

    public static boolean isOverheated(int tempTenthsC, int thermalStatus) {
        boolean tempHot = tempTenthsC != Integer.MIN_VALUE && tempTenthsC >= HOT_TEMP_TENTHS_C;
        return tempHot || thermalStatus >= THERMAL_SEVERE;
    }

    public static int nextChargeStallCount(boolean pluggedIn, boolean chargingOrFull, int current) {
        if (!pluggedIn || chargingOrFull) return 0;
        return Math.min(current + 1, CHARGE_STALL_CHECKS);
    }

    public static boolean isChargeStalled(int count) {
        return count >= CHARGE_STALL_CHECKS;
    }
}
