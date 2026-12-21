package dev.myvoucher;

import dev.myvoucher.command.MyVoucherCommand;
import dev.myvoucher.config.ConfigurationException;
import dev.myvoucher.config.PluginConfiguration;
import dev.myvoucher.config.TreasuryType;
import dev.myvoucher.database.DatabaseManager;
import dev.myvoucher.database.MigrationManager;
import dev.myvoucher.database.SqliteRepositories;
import dev.myvoucher.economy.EconomyService;
import dev.myvoucher.economy.VaultEconomyLocator;
import dev.myvoucher.i18n.MessageService;
import dev.myvoucher.repository.Repositories;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;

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
    private volatile DatabaseManager database;
    private ExecutorService databaseExecutor;
    private volatile CompletableFuture<Void> databaseStartup = CompletableFuture.completedFuture(null);
    private volatile Repositories repositories;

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
            startDatabaseAsync();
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

    private void startDatabaseAsync() {
        if (database != null) {
            return;
        }
        Path dataFolder = getDataFolder().toPath().toAbsolutePath().normalize();
        Path databasePath = dataFolder.resolve(configuration.databaseFile()).normalize();
        DatabaseManager manager = new DatabaseManager(
                databasePath, configuration.databaseBusyTimeoutMs(), getLogger());
        ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "myVoucher-database");
            thread.setDaemon(true);
            return thread;
        });
        database = manager;
        databaseExecutor = executor;
        databaseStartup = CompletableFuture.runAsync(() -> {
            try {
                manager.open();
                MigrationManager migrator = MigrationManager.builtIn();
                int applied = migrator.migrate(manager);
                int schemaVersion = migrator.currentVersion(manager);
                repositories = SqliteRepositories.create(manager);
                getLogger().info("SQLite database ready: " + databasePath
                        + " (schemaVersion=" + schemaVersion + ", appliedMigrations=" + applied + ")");
            } catch (Exception e) {
                getLogger().log(Level.SEVERE, "Failed to open SQLite database: " + databasePath, e);
                scheduleDatabaseFailure();
            }
        }, executor);
    }

    private void scheduleDatabaseFailure() {
        try {
            getServer().getScheduler().runTask(this, () -> {
                if (isEnabled()) {
                    getLogger().severe("Disabling myVoucher because the SQLite database could not be opened.");
                    getServer().getPluginManager().disablePlugin(this);
                }
            });
        } catch (RuntimeException e) {
            getLogger().log(Level.SEVERE, "Could not schedule myVoucher shutdown after database failure", e);
        }
    }

    private void closeDatabase() {
        ExecutorService executor = databaseExecutor;
        DatabaseManager manager = database;
        databaseExecutor = null;
        database = null;
        repositories = null;
        if (executor == null) {
            if (manager != null) {
                manager.close();
            }
            return;
        }

        try {
            if (!executor.isShutdown()) {
                executor.submit(() -> {
                    if (manager != null) {
                        manager.close();
                    }
                }).get(15, TimeUnit.SECONDS);
            } else if (manager != null) {
                manager.close();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (manager != null) {
                manager.close();
            }
        } catch (ExecutionException | TimeoutException | RejectedExecutionException e) {
            getLogger().log(Level.SEVERE, "Failed to close SQLite database cleanly", e);
            if (manager != null) {
                manager.close();
            }
        } finally {
            executor.shutdownNow();
        }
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
        closeDatabase();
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

    public DatabaseManager database() {
        return database;
    }

    public boolean isDatabaseReady() {
        DatabaseManager current = database;
        return current != null && current.isOpen() && repositories != null;
    }

    public Repositories repositories() {
        return repositories;
    }

    CompletableFuture<Void> databaseStartup() {
        return databaseStartup;
    }
}
