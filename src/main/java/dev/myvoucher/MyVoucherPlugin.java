package dev.myvoucher;

import dev.myvoucher.command.MyVoucherCommand;
import dev.myvoucher.config.ConfigurationException;
import dev.myvoucher.config.PluginConfiguration;
import dev.myvoucher.config.TreasuryType;
import dev.myvoucher.economy.EconomyService;
import dev.myvoucher.economy.VaultEconomyLocator;
import dev.myvoucher.i18n.MessageService;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;

/**
 * myVoucher plugin entry point. T002 covers configuration loading, Vault economy detection,
 * and initialization of the economy boundary. Voucher and money-moving business logic is not
 * implemented yet.
 */
public class MyVoucherPlugin extends JavaPlugin {

    private PluginConfiguration configuration;
    private MessageService messages;
    private EconomyService economy;
    private int effectiveCurrencyScale = -1;
    private String startupFailure = "Vault Economy provider is not available";
    private BukkitTask pendingEconomyCheck;
    private boolean commandRegistered;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            configuration = PluginConfiguration.from(getConfig());
        } catch (ConfigurationException e) {
            getLogger().severe("Invalid configuration: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        try {
            messages = MessageService.load(configuration, getLogger());
        } catch (IOException e) {
            getLogger().severe("Invalid message catalogs: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        if (configuration.feesEnabled() && configuration.treasuryType() == TreasuryType.NONE) {
            getLogger().warning(
                    "fees.enabled is true but treasury.type is NONE; fee-bearing issuance will be refused "
                            + "until a real treasury is configured.");
        }

        if (!attemptEconomyStartup()) {
            getLogger().info("Vault Economy is not ready yet (" + startupFailure
                    + "); rechecking after all plugins finish enabling.");
            pendingEconomyCheck = getServer().getScheduler().runTask(this, this::finalizeEconomyStartup);
        }
    }

    private boolean attemptEconomyStartup() {
        VaultEconomyLocator.Resolution resolution = VaultEconomyLocator.locate(getServer());
        if (!resolution.isAvailable()) {
            startupFailure = resolution.failureReason();
            return false;
        }

        EconomyService candidate = resolution.economy();
        try {
            int providerFractionalDigits = candidate.fractionalDigits();
            int scale = configuration.resolveCurrencyScale(providerFractionalDigits);
            configuration.requireFeeFitsScale(scale);

            economy = candidate;
            effectiveCurrencyScale = scale;
            if (!registerCommand()) {
                economy = null;
                effectiveCurrencyScale = -1;
                return false;
            }
            getLogger().info("myVoucher enabled: economy provider=" + candidate.providerName()
                    + ", providerFractionalDigits=" + providerFractionalDigits
                    + ", effectiveCurrencyScale=" + scale);
            return true;
        } catch (ConfigurationException | RuntimeException e) {
            String message = e.getMessage();
            startupFailure = message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
            return false;
        }
    }

    private void finalizeEconomyStartup() {
        pendingEconomyCheck = null;
        if (!isEnabled() || economy != null) {
            return;
        }
        if (attemptEconomyStartup()) {
            return;
        }
        getLogger().severe("Disabling myVoucher: " + startupFailure);
        getServer().getPluginManager().disablePlugin(this);
    }

    private boolean registerCommand() {
        if (commandRegistered) {
            return true;
        }
        PluginCommand command = getCommand("myvoucher");
        if (command == null) {
            startupFailure = "Command 'myvoucher' is missing from plugin.yml";
            return false;
        }
        MyVoucherCommand executor = new MyVoucherCommand(this);
        command.setExecutor(executor);
        command.setTabCompleter(executor);
        commandRegistered = true;
        return true;
    }

    @Override
    public void onDisable() {
        if (pendingEconomyCheck != null) {
            pendingEconomyCheck.cancel();
            pendingEconomyCheck = null;
        }
        if (commandRegistered) {
            PluginCommand command = getCommand("myvoucher");
            if (command != null) {
                command.setExecutor(null);
                command.setTabCompleter(null);
            }
            commandRegistered = false;
        }
        if (economy != null) {
            getLogger().info("myVoucher disabled.");
        }
        economy = null;
        effectiveCurrencyScale = -1;
        messages = null;
    }

    public PluginConfiguration configuration() {
        return configuration;
    }

    public MessageService messages() {
        return messages;
    }

    public EconomyService economy() {
        return economy;
    }

    public int effectiveCurrencyScale() {
        return effectiveCurrencyScale;
    }
}
