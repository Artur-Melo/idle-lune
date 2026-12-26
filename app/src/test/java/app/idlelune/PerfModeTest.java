package app.idlelune;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PerfModeTest {

    @Test
    public void modesHaveExpectedBudgets() {
        assertEquals(15, PerfMode.ECO.activeFps);
        assertEquals(1000, PerfMode.ECO.standbyStepMs);
        assertEquals(800, PerfMode.ECO.pumpIntervalMs);

        assertEquals(30, PerfMode.BALANCED.activeFps);
        assertEquals(500, PerfMode.BALANCED.standbyStepMs);
        assertEquals(400, PerfMode.BALANCED.pumpIntervalMs);

        assertEquals(60, PerfMode.PERFORMANCE.activeFps);
        assertEquals(333, PerfMode.PERFORMANCE.standbyStepMs);
        assertEquals(250, PerfMode.PERFORMANCE.pumpIntervalMs);
    }

    @Test
    public void fromKeyFallsBackToBalanced() {
        assertEquals(PerfMode.ECO, PerfMode.fromKey("eco"));
        assertEquals(PerfMode.BALANCED, PerfMode.fromKey("balanced"));
        assertEquals(PerfMode.PERFORMANCE, PerfMode.fromKey("performance"));
        assertEquals(PerfMode.BALANCED, PerfMode.fromKey(null));
        assertEquals(PerfMode.BALANCED, PerfMode.fromKey(""));
        assertEquals(PerfMode.BALANCED, PerfMode.fromKey("turbo"));
    }
}
