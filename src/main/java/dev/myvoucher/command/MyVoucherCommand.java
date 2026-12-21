package dev.myvoucher.command;

import dev.myvoucher.MyVoucherPlugin;
import dev.myvoucher.i18n.MessageKey;
import dev.myvoucher.i18n.MessageService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * T003 command surface. Only {@code /myvoucher [help]} is implemented; business subcommands
 * belong to later tasks.
 */
public final class MyVoucherCommand implements TabExecutor {

    public static final String VIEW_PERMISSION = "myvoucher.view";

    private final MyVoucherPlugin plugin;

    public MyVoucherCommand(MyVoucherPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        MessageService messages = plugin.messages();
        if (!sender.hasPermission(VIEW_PERMISSION)) {
            messages.send(sender, MessageKey.COMMAND_NO_PERMISSION);
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender, messages, label);
            return true;
        }

        messages.send(sender, MessageKey.COMMAND_UNKNOWN_SUBCOMMAND, Map.of("input", args[0]));
        messages.send(sender, MessageKey.COMMAND_USAGE_HINT, Map.of("label", label));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission(VIEW_PERMISSION)) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            if ("help".startsWith(prefix)) {
                return List.of("help");
            }
        }
        return List.of();
    }

    private static void sendHelp(CommandSender sender, MessageService messages, String label) {
        messages.send(sender, MessageKey.COMMAND_HELP_HEADER);
        messages.send(sender, MessageKey.COMMAND_HELP_ENTRY, Map.of("label", label));
        messages.send(sender, MessageKey.COMMAND_HELP_FOOTER);
    }
}
