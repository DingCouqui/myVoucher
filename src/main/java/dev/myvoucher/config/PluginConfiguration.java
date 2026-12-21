package dev.myvoucher.config;

import org.bukkit.configuration.file.FileConfiguration;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Validated, immutable view of config.yml. This class only describes configuration; economy operations
 * such as withdrawals and deposits are deliberately not part of the T002 bootstrap.
 */
public final class PluginConfiguration {

    public static final int CURRENT_CONFIG_VERSION = 1;
    public static final int MAX_FRACTIONAL_DIGITS_OVERRIDE = 18;
    public static final String DEFAULT_DATABASE_FILE = "data/myvoucher.db";
    public static final int DEFAULT_DATABASE_BUSY_TIMEOUT_MS = 5000;

    private final int configVersion;
    private final String defaultLocale;
    private final boolean useClientLocale;
    private final BigDecimal feePerVoucher;
    private final boolean feesEnabled;
    private final TreasuryType treasuryType;
    private final String treasuryBankAccount;
    private final UUID treasuryPlayerUuid;
    private final Integer fractionalDigitsOverride;
    private final String databaseFile;
    private final int databaseBusyTimeoutMs;

    private PluginConfiguration(
            int configVersion,
            String defaultLocale,
            boolean useClientLocale,
            BigDecimal feePerVoucher,
            boolean feesEnabled,
            TreasuryType treasuryType,
            String treasuryBankAccount,
            UUID treasuryPlayerUuid,
            Integer fractionalDigitsOverride,
            String databaseFile,
            int databaseBusyTimeoutMs
    ) {
        this.configVersion = configVersion;
        this.defaultLocale = defaultLocale;
        this.useClientLocale = useClientLocale;
        this.feePerVoucher = feePerVoucher;
        this.feesEnabled = feesEnabled;
        this.treasuryType = treasuryType;
        this.treasuryBankAccount = treasuryBankAccount;
        this.treasuryPlayerUuid = treasuryPlayerUuid;
        this.fractionalDigitsOverride = fractionalDigitsOverride;
        this.databaseFile = databaseFile;
        this.databaseBusyTimeoutMs = databaseBusyTimeoutMs;
    }

    public static PluginConfiguration from(FileConfiguration config) throws ConfigurationException {
        Objects.requireNonNull(config, "config");

        int configVersion = config.getInt("config-version", -1);
        if (configVersion != CURRENT_CONFIG_VERSION) {
            throw new ConfigurationException(
                    "config-version must be " + CURRENT_CONFIG_VERSION + " (found " + configVersion + ")");
        }

        String defaultLocale = config.getString("language.default-locale", "zh_CN");
        if (defaultLocale == null || defaultLocale.isBlank()) {
            throw new ConfigurationException("language.default-locale must not be blank");
        }
        defaultLocale = defaultLocale.trim();
        boolean useClientLocale = config.getBoolean("language.use-client-locale", true);

        int rawOverride = config.getInt("economy.fractional-digits-override", -1);
        if (rawOverride < -1 || rawOverride > MAX_FRACTIONAL_DIGITS_OVERRIDE) {
            throw new ConfigurationException(
                    "economy.fractional-digits-override must be -1 or between 0 and "
                            + MAX_FRACTIONAL_DIGITS_OVERRIDE);
        }
        Integer fractionalDigitsOverride = rawOverride == -1 ? null : rawOverride;

        boolean feesEnabled = config.getBoolean("fees.enabled", false);
        String feeText = config.getString("fees.per-voucher", "10.00");
        BigDecimal feePerVoucher;
        try {
            feePerVoucher = new BigDecimal(Objects.requireNonNull(feeText, "fees.per-voucher").trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ConfigurationException("fees.per-voucher must be a decimal amount", e);
        }
        if (feePerVoucher.signum() <= 0) {
            throw new ConfigurationException("fees.per-voucher must be greater than zero");
        }

        String treasuryTypeText = config.getString("treasury.type", "NONE");
        TreasuryType treasuryType;
        try {
            treasuryType = TreasuryType.valueOf(
                    Objects.requireNonNull(treasuryTypeText, "treasury.type").trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ConfigurationException("treasury.type must be NONE, BANK, or PLAYER", e);
        }

        String bankAccount = valueOrEmpty(config.getString("treasury.bank-account"));
        String playerUuidText = valueOrEmpty(config.getString("treasury.player-uuid"));
        UUID treasuryPlayerUuid = null;
        if (treasuryType == TreasuryType.BANK && bankAccount.isBlank()) {
            throw new ConfigurationException("treasury.bank-account is required when treasury.type is BANK");
        }
        if (treasuryType == TreasuryType.PLAYER) {
            if (playerUuidText.isBlank()) {
                throw new ConfigurationException("treasury.player-uuid is required when treasury.type is PLAYER");
            }
            try {
                treasuryPlayerUuid = UUID.fromString(playerUuidText);
            } catch (IllegalArgumentException e) {
                throw new ConfigurationException("treasury.player-uuid is not a valid UUID", e);
            }
        }

        String databaseFile = config.getString("database.file", DEFAULT_DATABASE_FILE);
        if (databaseFile == null || databaseFile.isBlank()) {
            throw new ConfigurationException("database.file must not be blank");
        }
        databaseFile = databaseFile.trim();
        int databaseBusyTimeoutMs = config.getInt(
                "database.busy-timeout-ms", DEFAULT_DATABASE_BUSY_TIMEOUT_MS);
        if (databaseBusyTimeoutMs < 0 || databaseBusyTimeoutMs > 600_000) {
            throw new ConfigurationException(
                    "database.busy-timeout-ms must be between 0 and 600000");
        }

        return new PluginConfiguration(
                configVersion,
                defaultLocale,
                useClientLocale,
                feePerVoucher,
                feesEnabled,
                treasuryType,
                bankAccount,
                treasuryPlayerUuid,
                fractionalDigitsOverride,
                databaseFile,
                databaseBusyTimeoutMs
        );
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Resolves the effective decimal scale before any values are converted to minor units.
     */
    public int resolveCurrencyScale(int providerFractionalDigits) {
        if (fractionalDigitsOverride != null) {
            return fractionalDigitsOverride;
        }
        return providerFractionalDigits >= 0 ? providerFractionalDigits : 2;
    }

    /**
     * Rejects a fee amount that cannot be represented exactly at the effective currency scale.
     */
    public void requireFeeFitsScale(int currencyScale) throws ConfigurationException {
        int amountScale = Math.max(0, feePerVoucher.stripTrailingZeros().scale());
        if (amountScale > currencyScale) {
            throw new ConfigurationException(
                    "fees.per-voucher has more decimal places than the effective currency scale "
                            + currencyScale);
        }
    }

    public int configVersion() {
        return configVersion;
    }

    public String defaultLocale() {
        return defaultLocale;
    }

    public boolean useClientLocale() {
        return useClientLocale;
    }

    public BigDecimal feePerVoucher() {
        return feePerVoucher;
    }

    public boolean feesEnabled() {
        return feesEnabled;
    }

    public TreasuryType treasuryType() {
        return treasuryType;
    }

    public String treasuryBankAccount() {
        return treasuryBankAccount;
    }

    public UUID treasuryPlayerUuid() {
        return treasuryPlayerUuid;
    }

    public Integer fractionalDigitsOverride() {
        return fractionalDigitsOverride;
    }

    public String databaseFile() {
        return databaseFile;
    }

    public int databaseBusyTimeoutMs() {
        return databaseBusyTimeoutMs;
    }
}
