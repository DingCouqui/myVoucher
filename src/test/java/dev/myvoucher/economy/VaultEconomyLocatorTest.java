package dev.myvoucher.economy;

import dev.myvoucher.testsupport.FakeEconomy;
import org.bukkit.plugin.ServicePriority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaultEconomyLocatorTest {

    @AfterEach
    void tearDown() {
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
    }

    @Test
    void reportsMissingVaultPlugin() {
        ServerMock server = MockBukkit.mock();

        VaultEconomyLocator.Resolution resolution = VaultEconomyLocator.locate(server);

        assertFalse(resolution.isAvailable());
        assertTrue(resolution.failureReason().contains("Vault plugin is not installed"));
    }

    @Test
    void reportsMissingEconomyProvider() {
        ServerMock server = MockBukkit.mock();
        enableVault(server);

        VaultEconomyLocator.Resolution resolution = VaultEconomyLocator.locate(server);

        assertFalse(resolution.isAvailable());
        assertTrue(resolution.failureReason().contains("No Vault Economy provider"));
    }

    @Test
    void reportsDisabledProvider() {
        ServerMock server = MockBukkit.mock();
        PluginMock vault = enableVault(server);
        server.getServicesManager().register(
                net.milkbowl.vault.economy.Economy.class,
                FakeEconomy.create("DisabledEconomy", false, 2),
                vault,
                ServicePriority.Normal);

        VaultEconomyLocator.Resolution resolution = VaultEconomyLocator.locate(server);

        assertFalse(resolution.isAvailable());
        assertTrue(resolution.failureReason().contains("not enabled"));
    }

    @Test
    void adaptsTheRegisteredVaultEconomy() {
        ServerMock server = MockBukkit.mock();
        PluginMock vault = enableVault(server);
        server.getServicesManager().register(
                net.milkbowl.vault.economy.Economy.class,
                FakeEconomy.create("Essentials Economy", true, 2),
                vault,
                ServicePriority.Normal);

        VaultEconomyLocator.Resolution resolution = VaultEconomyLocator.locate(server);

        assertTrue(resolution.isAvailable());
        assertEquals("Essentials Economy", resolution.economy().providerName());
        assertTrue(resolution.economy().isAvailable());
        assertEquals(2, resolution.economy().fractionalDigits());
    }

    private static PluginMock enableVault(ServerMock server) {
        PluginMock vault = MockBukkit.createMockPlugin("Vault");
        if (!vault.isEnabled()) {
            server.getPluginManager().enablePlugin(vault);
        }
        return vault;
    }
}
