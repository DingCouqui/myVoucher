package dev.myvoucher.economy;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Objects;

/**
 * Finds the Vault plugin and the currently registered Vault Economy provider.
 */
public final class VaultEconomyLocator {

    private VaultEconomyLocator() {
    }

    public record Resolution(EconomyService economy, String failureReason) {

        public boolean isAvailable() {
            return economy != null;
        }

        static Resolution ready(EconomyService economy) {
            return new Resolution(economy, null);
        }

        static Resolution unavailable(String reason) {
            return new Resolution(null, reason);
        }
    }

    public static Resolution locate(Server server) {
        Objects.requireNonNull(server, "server");

        Plugin vaultPlugin = server.getPluginManager().getPlugin("Vault");
        if (vaultPlugin == null) {
            return Resolution.unavailable("Vault plugin is not installed");
        }
        if (!vaultPlugin.isEnabled()) {
            return Resolution.unavailable("Vault plugin is not enabled");
        }

        RegisteredServiceProvider<Economy> registration =
                server.getServicesManager().getRegistration(Economy.class);
        if (registration == null || registration.getProvider() == null) {
            return Resolution.unavailable("No Vault Economy provider is registered");
        }

        Economy provider = registration.getProvider();
        String providerName = safeName(provider);
        try {
            if (!provider.isEnabled()) {
                return Resolution.unavailable(
                        "Vault Economy provider '" + providerName + "' is registered but not enabled");
            }
        } catch (RuntimeException e) {
            return Resolution.unavailable(
                    "Vault Economy provider '" + providerName + "' failed its availability check: "
                            + e.getClass().getSimpleName());
        }

        return Resolution.ready(new VaultEconomyProvider(provider));
    }

    private static String safeName(Economy economy) {
        try {
            String name = economy.getName();
            if (name != null && !name.isBlank()) {
                return name;
            }
        } catch (RuntimeException ignored) {
            // Use the class name for diagnostics.
        }
        return economy.getClass().getSimpleName();
    }
}
