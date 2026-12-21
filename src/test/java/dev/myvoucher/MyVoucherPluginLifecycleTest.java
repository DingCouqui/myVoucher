package dev.myvoucher;

import dev.myvoucher.testsupport.FakeEconomy;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.ServicePriority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyVoucherPluginLifecycleTest {

    @AfterEach
    void tearDown() {
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
    }

    @Test
    void enablesAndInitializesEconomyWhenVaultProviderIsAvailable() {
        ServerMock server = MockBukkit.mock();
        PluginMock vault = enableVault(server);
        registerEconomy(server, vault, FakeEconomy.create("Essentials Economy", true, 2));

        MyVoucherPlugin plugin = MockBukkit.load(MyVoucherPlugin.class);

        assertTrue(plugin.isEnabled());
        assertNotNull(plugin.configuration());
        assertNotNull(plugin.economy());
        assertEquals("Essentials Economy", plugin.economy().providerName());
        assertEquals(2, plugin.effectiveCurrencyScale());
    }

    @Test
    void waitsForStartupToFinishThenInitializesALateProvider() {
        ServerMock server = MockBukkit.mock();
        PluginMock vault = enableVault(server);

        MyVoucherPlugin plugin = MockBukkit.load(MyVoucherPlugin.class);

        assertTrue(plugin.isEnabled());
        assertNull(plugin.economy());

        registerEconomy(server, vault, FakeEconomy.create("LateEconomy", true, 3));
        server.getScheduler().performOneTick();

        assertTrue(plugin.isEnabled());
        assertNotNull(plugin.economy());
        assertEquals("LateEconomy", plugin.economy().providerName());
        assertEquals(3, plugin.effectiveCurrencyScale());
    }

    @Test
    void disablesItselfWhenNoEconomyWasAvailableAtStartup() {
        ServerMock server = MockBukkit.mock();
        enableVault(server);

        MyVoucherPlugin plugin = MockBukkit.load(MyVoucherPlugin.class);
        assertTrue(plugin.isEnabled());

        server.getScheduler().performOneTick();

        assertFalse(plugin.isEnabled());
        assertNull(plugin.economy());
        assertEquals(-1, plugin.effectiveCurrencyScale());
    }

    private static PluginMock enableVault(ServerMock server) {
        PluginMock vault = MockBukkit.createMockPlugin("Vault");
        if (!vault.isEnabled()) {
            server.getPluginManager().enablePlugin(vault);
        }
        return vault;
    }

    private static void registerEconomy(ServerMock server, PluginMock owner, Economy economy) {
        server.getServicesManager().register(Economy.class, economy, owner, ServicePriority.Normal);
    }
}
