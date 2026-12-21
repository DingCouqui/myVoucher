package dev.myvoucher;

import dev.myvoucher.i18n.MessageService;
import dev.myvoucher.testsupport.FakeEconomy;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.ServicePriority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyVoucherCommandTest {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private ServerMock server;
    private MyVoucherPlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        PluginMock vault = MockBukkit.createMockPlugin("Vault");
        if (!vault.isEnabled()) {
            server.getPluginManager().enablePlugin(vault);
        }
        server.getServicesManager().register(
                net.milkbowl.vault.economy.Economy.class,
                FakeEconomy.create("Essentials Economy", true, 2),
                vault,
                ServicePriority.Normal);
        plugin = MockBukkit.load(MyVoucherPlugin.class);
        assertTrue(plugin.isEnabled());
        assertNotNull(plugin.messages());
        assertNotNull(server.getPluginCommand("myvoucher"));
    }

    @AfterEach
    void tearDown() {
        if (MockBukkit.isMocked()) {
            MockBukkit.unmock();
        }
    }

    @Test
    void helpUsesEnglishClientLocale() {
        PlayerMock player = server.addPlayer("EnglishPlayer");
        player.setLocale(Locale.US);

        assertTrue(player.performCommand("myvoucher"));

        assertEquals("myVoucher command help", nextPlain(player));
        assertEquals("/myvoucher help - Show available commands", nextPlain(player));
        assertEquals("More commands will be enabled in later versions.", nextPlain(player));
    }

    @Test
    void helpUsesChineseClientLocale() {
        PlayerMock player = server.addPlayer("ChinesePlayer");
        player.setLocale(Locale.SIMPLIFIED_CHINESE);

        assertTrue(player.performCommand("myvoucher help"));

        assertEquals("myVoucher 命令帮助", nextPlain(player));
        assertEquals("/myvoucher help - 显示可用命令", nextPlain(player));
        assertEquals("其他命令将在后续版本中逐步开放。", nextPlain(player));
    }

    @Test
    void unsupportedClientLocaleUsesConfiguredDefault() {
        PlayerMock player = server.addPlayer("FrenchPlayer");
        player.setLocale(Locale.FRANCE);

        assertTrue(player.performCommand("myvoucher"));

        assertEquals("myVoucher 命令帮助", nextPlain(player));
        nextPlain(player);
        nextPlain(player);
    }

    @Test
    void unknownSubcommandReportsLiteralInputAndUsageHint() {
        PlayerMock player = server.addPlayer("UnknownCommandPlayer");
        player.setLocale(Locale.US);

        assertTrue(player.performCommand("myvoucher frobnicate"));

        assertEquals("Unknown subcommand: frobnicate", nextPlain(player));
        assertEquals("Use /myvoucher help to see available commands.", nextPlain(player));
    }

    @Test
    void unknownSubcommandEscapesMiniMessageInput() {
        PlayerMock player = server.addPlayer("InjectedPlayer");
        player.setLocale(Locale.US);

        assertTrue(player.performCommand("myvoucher <red>boom</red>"));

        assertEquals("Unknown subcommand: <red>boom</red>", nextPlain(player));
        nextPlain(player);
    }

    @Test
    void missingViewPermissionGetsLocalizedDenial() {
        PlayerMock player = server.addPlayer("RestrictedPlayer");
        player.setLocale(Locale.US);
        player.addAttachment(plugin, "myvoucher.view", false);

        assertTrue(player.performCommand("myvoucher"));

        assertEquals("You do not have permission to use this command.", nextPlain(player));
    }

    @Test
    void tabCompletionOffersOnlyHelp() {
        PlayerMock player = server.addPlayer("TabPlayer");
        PluginCommand command = server.getPluginCommand("myvoucher");
        assertNotNull(command);

        assertEquals(List.of("help"), command.tabComplete(player, "myvoucher", new String[]{"he"}));
        assertTrue(command.tabComplete(player, "myvoucher", new String[]{"x"}).isEmpty());
    }

    private static String nextPlain(PlayerMock player) {
        Component message = player.nextComponentMessage();
        assertNotNull(message, "expected another message from the command");
        return PLAIN.serialize(message);
    }
}
