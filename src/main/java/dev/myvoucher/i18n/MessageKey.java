package dev.myvoucher.i18n;

/**
 * Stable identifiers for player-visible messages. The string key is stored in the language catalogs.
 */
public enum MessageKey {
    COMMAND_HELP_HEADER("command.help.header"),
    COMMAND_HELP_ENTRY("command.help.entry"),
    COMMAND_HELP_FOOTER("command.help.footer"),
    COMMAND_UNKNOWN_SUBCOMMAND("command.unknown-subcommand"),
    COMMAND_USAGE_HINT("command.usage-hint"),
    COMMAND_NO_PERMISSION("command.no-permission");

    private final String key;

    MessageKey(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
