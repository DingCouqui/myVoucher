package dev.myvoucher;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Infrastructure smoke tests for the T001 skeleton. They intentionally test no voucher behavior.
 */
class BuildSkeletonTest {

    @Test
    void compilesAndRunsOnJava25() {
        assertEquals(25, Runtime.version().feature());
    }

    @Test
    void mockBukkitStartsWithTheConfiguredPaperApi() {
        try {
            ServerMock server = MockBukkit.mock();
            assertNotNull(server);
        } finally {
            MockBukkit.unmock();
        }
    }
}
