package dev.javaruntime.telemetry;

import org.junit.jupiter.api.Test;
import static dev.javaruntime.api.RuntimePressureSnapshot.*;
import static dev.javaruntime.telemetry.HitchClassifier.*;
import static org.junit.jupiter.api.Assertions.*;

class HitchClassifierTest {
    @Test
    void ratiosAndIndependentCauses() {
        assertEquals(CPU_SAT, classify(100, 85, false, 84));
        assertEquals(IO_WAIT, classify(100, 49, false, 0));
        assertEquals(0, classify(100, 50, false, 84));
        assertEquals(0, classify(100, 84, false, -1));
        assertEquals(0, classify(100, -1, false, -1));
        assertEquals(GC, classify(100, 60, true, 30));
        assertEquals(JIT_CODE_CACHE, classify(100, 50, false, 85));
        assertEquals(CPU_SAT | GC | JIT_CODE_CACHE, classify(100, 90, true, 98));
        assertEquals(IO_WAIT | GC, classify(100, 10, true, 0));
    }

    @Test
    void halfOpenIntersectionIncludesGcEndingAfterHitchAndNanoTimeWrap() {
        assertTrue(overlaps(100, 50, 51, 5));
        assertTrue(overlaps(100, 50, 150, 101));
        assertFalse(overlaps(100, 50, 50, 10));
        assertFalse(overlaps(100, 50, 110, 10));
        assertFalse(overlaps(100, 50, 70, 0));
        assertTrue(overlaps(Long.MIN_VALUE + 7, 20, Long.MAX_VALUE - 3, 4));
        assertTrue(overlaps(Long.MAX_VALUE - 2, 10, Long.MIN_VALUE + 2, 8));
        assertFalse(overlaps(Long.MIN_VALUE + 7, 7, Long.MAX_VALUE, 10));
    }
}
