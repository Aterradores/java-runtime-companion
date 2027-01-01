package dev.javaruntime;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServerReportTest {
    @Test void explainsSynchronousIoOnlyWhenEnabled() {
        String on = JavaRuntimeCompanion.writeStatus(true);
        assertTrue(on.contains("sync-chunk-writes · activo"));
        assertTrue(on.contains("E/S"));
        String off = JavaRuntimeCompanion.writeStatus(false);
        assertTrue(off.contains("inactivo"));
        assertFalse(off.contains("E/S"));
    }
}
