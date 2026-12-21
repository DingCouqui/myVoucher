package dev.myvoucher.economy;

import net.milkbowl.vault.economy.Economy;

import java.util.Objects;

/**
 * Adapter around the Vault {@link Economy} service supplied by the server.
 */
public final class VaultEconomyProvider implements EconomyService {

    private final Economy economy;

    public VaultEconomyProvider(Economy economy) {
        this.economy = Objects.requireNonNull(economy, "economy");
    }

    @Override
    public String providerName() {
        try {
            String name = economy.getName();
            if (name != null && !name.isBlank()) {
                return name;
            }
        } catch (RuntimeException ignored) {
            // Fall through to the provider class name for diagnostics.
        }
        return economy.getClass().getSimpleName();
    }

    @Override
    public boolean isAvailable() {
        try {
            return economy.isEnabled();
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public int fractionalDigits() {
        return economy.fractionalDigits();
    }
}
