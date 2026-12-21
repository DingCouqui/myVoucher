package dev.myvoucher.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PluginConfigurationTest {

    @Test
    void bundledDefaultsMatchTheConfirmedConfiguration() throws Exception {
        PluginConfiguration configuration = PluginConfiguration.from(loadBundledDefaults());

        assertEquals(1, configuration.configVersion());
        assertEquals("zh_CN", configuration.defaultLocale());
        assertEquals(true, configuration.useClientLocale());
        assertFalse(configuration.feesEnabled());
        assertEquals(0, new BigDecimal("10.00").compareTo(configuration.feePerVoucher()));
        assertEquals(TreasuryType.NONE, configuration.treasuryType());
        assertEquals("", configuration.treasuryBankAccount());
        assertNull(configuration.treasuryPlayerUuid());
        assertNull(configuration.fractionalDigitsOverride());
        assertEquals("data/myvoucher.db", configuration.databaseFile());
        assertEquals(5000, configuration.databaseBusyTimeoutMs());

        assertEquals(2, configuration.resolveCurrencyScale(2));
        assertEquals(0, configuration.resolveCurrencyScale(0));
        assertEquals(2, configuration.resolveCurrencyScale(-1));
        configuration.requireFeeFitsScale(2);
    }

    @Test
    void validatesDatabaseSettings() throws Exception {
        YamlConfiguration custom = loadBundledDefaults();
        custom.set("database.file", "custom/vouchers.sqlite");
        custom.set("database.busy-timeout-ms", 12000);
        PluginConfiguration configuration = PluginConfiguration.from(custom);
        assertEquals("custom/vouchers.sqlite", configuration.databaseFile());
        assertEquals(12000, configuration.databaseBusyTimeoutMs());

        YamlConfiguration blankFile = loadBundledDefaults();
        blankFile.set("database.file", "   ");
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(blankFile));

        YamlConfiguration negativeTimeout = loadBundledDefaults();
        negativeTimeout.set("database.busy-timeout-ms", -1);
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(negativeTimeout));

        YamlConfiguration excessiveTimeout = loadBundledDefaults();
        excessiveTimeout.set("database.busy-timeout-ms", 600001);
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(excessiveTimeout));
    }

    @Test
    void explicitScaleOverridesProviderValue() throws Exception {
        YamlConfiguration yaml = loadBundledDefaults();
        yaml.set("economy.fractional-digits-override", 0);
        yaml.set("fees.per-voucher", "10.50");

        PluginConfiguration configuration = PluginConfiguration.from(yaml);

        assertEquals(0, configuration.resolveCurrencyScale(3));
        assertThrows(ConfigurationException.class, () -> configuration.requireFeeFitsScale(0));
        configuration.requireFeeFitsScale(2);
    }

    @Test
    void providerScaleMakesAnOverPreciseFeeInvalid() throws Exception {
        YamlConfiguration yaml = loadBundledDefaults();
        yaml.set("fees.per-voucher", "10.05");
        PluginConfiguration configuration = PluginConfiguration.from(yaml);

        assertThrows(ConfigurationException.class, () -> configuration.requireFeeFitsScale(1));
        configuration.requireFeeFitsScale(2);
    }

    @Test
    void rejectsUnknownConfigVersion() throws Exception {
        YamlConfiguration yaml = loadBundledDefaults();
        yaml.set("config-version", 999);

        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(yaml));
    }

    @Test
    void rejectsInvalidFeeAmounts() throws Exception {
        YamlConfiguration zero = loadBundledDefaults();
        zero.set("fees.per-voucher", "0.00");
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(zero));

        YamlConfiguration negative = loadBundledDefaults();
        negative.set("fees.per-voucher", "-1.00");
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(negative));

        YamlConfiguration text = loadBundledDefaults();
        text.set("fees.per-voucher", "ten");
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(text));
    }

    @Test
    void rejectsInvalidTreasuryConfiguration() throws Exception {
        YamlConfiguration unknownType = loadBundledDefaults();
        unknownType.set("treasury.type", "SOMEWHERE");
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(unknownType));

        YamlConfiguration missingBank = loadBundledDefaults();
        missingBank.set("treasury.type", "BANK");
        missingBank.set("treasury.bank-account", "");
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(missingBank));

        YamlConfiguration badUuid = loadBundledDefaults();
        badUuid.set("treasury.type", "PLAYER");
        badUuid.set("treasury.player-uuid", "not-a-uuid");
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(badUuid));
    }

    @Test
    void parsesValidTreasuryTargets() throws Exception {
        YamlConfiguration bank = loadBundledDefaults();
        bank.set("treasury.type", "BANK");
        bank.set("treasury.bank-account", "voucher-treasury");
        PluginConfiguration bankConfiguration = PluginConfiguration.from(bank);
        assertEquals(TreasuryType.BANK, bankConfiguration.treasuryType());
        assertEquals("voucher-treasury", bankConfiguration.treasuryBankAccount());

        UUID playerId = UUID.randomUUID();
        YamlConfiguration player = loadBundledDefaults();
        player.set("treasury.type", "PLAYER");
        player.set("treasury.player-uuid", playerId.toString());
        PluginConfiguration playerConfiguration = PluginConfiguration.from(player);
        assertEquals(TreasuryType.PLAYER, playerConfiguration.treasuryType());
        assertEquals(playerId, playerConfiguration.treasuryPlayerUuid());

        YamlConfiguration invalidOverride = loadBundledDefaults();
        invalidOverride.set("economy.fractional-digits-override", 19);
        assertThrows(ConfigurationException.class, () -> PluginConfiguration.from(invalidOverride));
    }

    private static YamlConfiguration loadBundledDefaults() throws Exception {
        try (InputStream input = PluginConfigurationTest.class.getClassLoader().getResourceAsStream("config.yml")) {
            assertNotNull(input, "config.yml must be on the test classpath");
            try (InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                YamlConfiguration yaml = new YamlConfiguration();
                yaml.load(reader);
                return yaml;
            }
        }
    }
}
