package app.idlelune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WatchdogPolicyTest {

    @Test
    public void retryDelayGrowsExponentiallyAndCaps() {
        assertEquals(5_000L, WatchdogPolicy.retryDelayMs(0));
        assertEquals(5_000L, WatchdogPolicy.retryDelayMs(1));
        assertEquals(10_000L, WatchdogPolicy.retryDelayMs(2));
        assertEquals(20_000L, WatchdogPolicy.retryDelayMs(3));
        assertEquals(40_000L, WatchdogPolicy.retryDelayMs(4));
        assertEquals(80_000L, WatchdogPolicy.retryDelayMs(5));
        assertEquals(120_000L, WatchdogPolicy.retryDelayMs(6));
        assertEquals(120_000L, WatchdogPolicy.retryDelayMs(7));
        assertEquals(120_000L, WatchdogPolicy.retryDelayMs(100));
    }

    @Test
    public void stallCountsOnlyWhenFramesArePendingAndStuck() {
        // Sem quadros pendentes nao ha travamento (jogo ocioso): zera.
        assertEquals(0, WatchdogPolicy.nextStallCount(100, 100, 0, 2));
        // Primeira leitura: ainda sem referencia anterior.
        assertEquals(0, WatchdogPolicy.nextStallCount(-1, 100, 3, 0));
        assertEquals(0, WatchdogPolicy.nextStallCount(-1, 100, 3, 2));
        // Pendentes e nenhum quadro novo: acumula.
        assertEquals(1, WatchdogPolicy.nextStallCount(100, 100, 3, 0));
        assertEquals(2, WatchdogPolicy.nextStallCount(100, 80, 3, 1));
        // Quadro novo entregue: zera.
        assertEquals(0, WatchdogPolicy.nextStallCount(100, 101, 3, 2));
    }

    @Test
    public void stalledAfterThreeConsecutiveProbes() {
        assertFalse(WatchdogPolicy.isStalled(0));
        assertFalse(WatchdogPolicy.isStalled(2));
        assertTrue(WatchdogPolicy.isStalled(3));
        assertTrue(WatchdogPolicy.isStalled(4));
    }

    @Test
    public void loadTimeoutUsesStartTime() {
        assertFalse(WatchdogPolicy.isLoadTimedOut(1_000L, 0L));
        assertFalse(WatchdogPolicy.isLoadTimedOut(45_000L, 1_000L));
        assertTrue(WatchdogPolicy.isLoadTimedOut(46_000L, 1_000L));
        assertTrue(WatchdogPolicy.isLoadTimedOut(45_001L, 1L));
    }

    @Test
    public void remainingSecondsRoundsUpAndNeverNegative() {
        assertEquals(0L, WatchdogPolicy.remainingSeconds(5_000L, 5_000L));
        assertEquals(0L, WatchdogPolicy.remainingSeconds(5_000L, 4_000L));
        assertEquals(1L, WatchdogPolicy.remainingSeconds(5_000L, 5_001L));
        assertEquals(5L, WatchdogPolicy.remainingSeconds(5_000L, 10_000L));
        assertEquals(5L, WatchdogPolicy.remainingSeconds(5_000L, 9_001L));
    }
}
