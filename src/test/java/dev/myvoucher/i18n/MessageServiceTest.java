package dev.myvoucher.i18n;

import dev.myvoucher.config.PluginConfiguration;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageServiceTest {

    private static final Logger LOGGER = Logger.getLogger("myvoucher-message-test");

    @Test
    void bundledCatalogsLoadAndRenderBothLanguages() throws Exception {
        MessageService service = MessageService.load(defaultConfiguration(), LOGGER);

        assertEquals(Set.of("zh_CN", "en_US"), service.supportedLocales());
        assertEquals("zh_CN", service.defaultLocale());
        assertTrue(service.renderPlain("zh_CN", MessageKey.COMMAND_HELP_HEADER, Map.of()).contains("命令帮助"));
        assertTrue(service.renderPlain("en_US", MessageKey.COMMAND_HELP_HEADER, Map.of()).contains("command help"));
    }

    @Test
    void localeResolutionNormalizesTagsAndFallsBack() {
        LocaleResolver resolver = new LocaleResolver("zh_CN", true, Set.of("zh_CN", "en_US"), LOGGER);

        assertEquals("en_US", resolver.resolve(Locale.US));
        assertEquals("en_US", resolver.resolve(Locale.ENGLISH));
        assertEquals("zh_CN", resolver.resolve(Locale.CHINA));
        assertEquals("zh_CN", resolver.resolve(Locale.FRANCE));
        assertEquals("zh_CN", resolver.defaultLocale());

        LocaleResolver fallback = new LocaleResolver("fr_FR", true, Set.of("zh_CN", "en_US"), LOGGER);
        assertEquals("zh_CN", fallback.defaultLocale());
    }

    @Test
    void clientLocaleSettingControlsPlayerResolution() {
        ServerMock server = MockBukkit.mock();
        try {
            PlayerMock player = server.addPlayer("LocalePlayer");
            player.setLocale(Locale.US);
            Set<String> supported = Set.of("zh_CN", "en_US");

            LocaleResolver clientLocale = new LocaleResolver("zh_CN", true, supported, LOGGER);
            LocaleResolver serverLocale = new LocaleResolver("zh_CN", false, supported, LOGGER);

            assertEquals("en_US", clientLocale.resolve(player));
            assertEquals("zh_CN", serverLocale.resolve(player));
        } finally {
            MockBukkit.unmock();
        }
    }

    @Test
    void placeholdersAreLiteralTextAndNotMiniMessageTags() throws Exception {
        MessageService service = MessageService.load(defaultConfiguration(), LOGGER);

        Component component = service.render(
                "en_US", MessageKey.COMMAND_UNKNOWN_SUBCOMMAND, Map.of("input", "<red>boom</red>"));

        assertEquals("Unknown subcommand: <red>boom</red>",
                PlainTextComponentSerializer.plainText().serialize(component));
    }

    @Test
    void missingKeyFallsBackToDefaultLanguageThenBuiltInChinese() {
        MessageCatalog zhCn = MessageCatalog.of("zh_CN", Map.of("greeting", "你好 {name}"));
        MessageCatalog enUs = MessageCatalog.of("en_US", Map.of("other", "Other"));
        MessageService service = new MessageService(
                Map.of("zh_CN", zhCn, "en_US", enUs),
                new LocaleResolver("en_US", true, Set.of("zh_CN", "en_US"), LOGGER),
                LOGGER);

        String fallback = PlainTextComponentSerializer.plainText().serialize(
                service.renderRaw("en_US", "greeting", Map.of("name", "Ada")));
        String unknown = PlainTextComponentSerializer.plainText().serialize(
                service.renderRaw("en_US", "no.such.key", Map.of()));

        assertEquals("你好 Ada", fallback);
        assertEquals("no.such.key", unknown);
    }

    @Test
    void validationRejectsDifferentKeysOrPlaceholderSets() {
        MessageCatalog zh = MessageCatalog.of("zh_CN", Map.of("greeting", "你好 {name}"));
        MessageCatalog differentKey = MessageCatalog.of("en_US", Map.of("hello", "Hello {name}"));
        MessageCatalog differentPlaceholder = MessageCatalog.of("en_US", Map.of("greeting", "Hello {who}"));

        assertThrows(IOException.class, () -> MessageService.validateCatalogs(
                Map.of("zh_CN", zh, "en_US", differentKey)));
        assertThrows(IOException.class, () -> MessageService.validateCatalogs(
                Map.of("zh_CN", zh, "en_US", differentPlaceholder)));
    }

    private static PluginConfiguration defaultConfiguration() throws Exception {
        try (InputStream input = MessageServiceTest.class.getClassLoader().getResourceAsStream("config.yml")) {
            assertNotNull(input, "config.yml must be on the test classpath");
            try (InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                YamlConfiguration yaml = new YamlConfiguration();
                yaml.load(reader);
                return PluginConfiguration.from(yaml);
            }
        }
    }
}
