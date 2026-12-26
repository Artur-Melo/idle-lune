package app.idlelune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HealthRulesTest {

    @Test
    public void hotAt43DegreesOrSevereThermal() {
        assertFalse(HealthRules.isOverheated(Integer.MIN_VALUE, 0));
        assertFalse(HealthRules.isOverheated(429, 2));
        assertFalse(HealthRules.isOverheated(350, 2));
        assertTrue(HealthRules.isOverheated(430, 0));
        assertTrue(HealthRules.isOverheated(450, 1));
        assertTrue(HealthRules.isOverheated(300, HealthRules.THERMAL_SEVERE));
        assertTrue(HealthRules.isOverheated(Integer.MIN_VALUE, 4));
    }

    @Test
    public void chargeStallNeedsThreeChecksWhilePluggedAndNotCharging() {
        int c = 0;
        c = HealthRules.nextChargeStallCount(true, false, c);
        assertEquals(1, c);
        assertFalse(HealthRules.isChargeStalled(c));
        c = HealthRules.nextChargeStallCount(true, false, c);
        assertEquals(2, c);
        assertFalse(HealthRules.isChargeStalled(c));
        c = HealthRules.nextChargeStallCount(true, false, c);
        assertEquals(3, c);
        assertTrue(HealthRules.isChargeStalled(c));
        // Continua limitado ao limiar.
        assertEquals(3, HealthRules.nextChargeStallCount(true, false, c));
    }

    @Test
    public void chargeStallResetsWhenChargingOrUnplugged() {
        assertEquals(0, HealthRules.nextChargeStallCount(true, true, 2));
        assertEquals(0, HealthRules.nextChargeStallCount(false, false, 2));
        assertFalse(HealthRules.isChargeStalled(2));
    }
}
