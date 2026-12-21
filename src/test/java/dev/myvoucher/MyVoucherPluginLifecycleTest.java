package dev.myvoucher;

import dev.myvoucher.testsupport.FakeEconomy;
import dev.myvoucher.database.MigrationManager;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.ServicePriority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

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
    void enablesAndInitializesEconomyWhenVaultProviderIsAvailable() throws Exception {
        ServerMock server = MockBukkit.mock();
        PluginMock vault = enableVault(server);
        registerEconomy(server, vault, FakeEconomy.create("Essentials Economy", true, 2));

        MyVoucherPlugin plugin = MockBukkit.load(MyVoucherPlugin.class);

        assertTrue(plugin.isEnabled());
        assertNotNull(plugin.configuration());
        assertNotNull(plugin.economy());
        assertEquals("Essentials Economy", plugin.economy().providerName());
        assertEquals(2, plugin.effectiveCurrencyScale());

        plugin.databaseStartup().get(15, TimeUnit.SECONDS);
        assertTrue(plugin.isDatabaseReady());
        assertNotNull(plugin.repositories());
        assertNotNull(plugin.database());
        assertTrue(Files.isRegularFile(plugin.database().databaseFile()));
        assertEquals(1, MigrationManager.builtIn().currentVersion(plugin.database()));
    }

    @Test
    void waitsForStartupToFinishThenInitializesALateProvider() throws Exception {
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

        plugin.databaseStartup().get(15, TimeUnit.SECONDS);
        assertTrue(plugin.isDatabaseReady());
        assertNotNull(plugin.repositories());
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
        assertNull(plugin.database());
        assertFalse(plugin.isDatabaseReady());
        assertNull(plugin.repositories());
    }

    @Test
    void closesDatabaseOnDisable() throws Exception {
        ServerMock server = MockBukkit.mock();
        PluginMock vault = enableVault(server);
        registerEconomy(server, vault, FakeEconomy.create("Essentials Economy", true, 2));
        MyVoucherPlugin plugin = MockBukkit.load(MyVoucherPlugin.class);
        plugin.databaseStartup().get(15, TimeUnit.SECONDS);
        var database = plugin.database();
        assertNotNull(database);
        assertTrue(database.isOpen());
        assertNotNull(plugin.repositories());

        server.getPluginManager().disablePlugin(plugin);

        assertFalse(database.isOpen());
        assertNull(plugin.database());
        assertFalse(plugin.isDatabaseReady());
        assertNull(plugin.repositories());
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
