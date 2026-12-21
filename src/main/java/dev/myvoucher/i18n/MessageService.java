package dev.myvoucher.i18n;

import dev.myvoucher.config.PluginConfiguration;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders localized Adventure components from the bundled zh_CN and en_US catalogs.
 */
public final class MessageService {

    private static final List<String> BUILT_IN_LOCALES = List.of("zh_CN", "en_US");
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{([A-Za-z][A-Za-z0-9_]*)}");
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN_TEXT = PlainTextComponentSerializer.plainText();

    private final Map<String, MessageCatalog> catalogs;
    private final LocaleResolver localeResolver;
    private final Logger logger;
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    MessageService(Map<String, MessageCatalog> catalogs, LocaleResolver localeResolver, Logger logger) {
        this.catalogs = Collections.unmodifiableMap(new LinkedHashMap<>(catalogs));
        this.localeResolver = Objects.requireNonNull(localeResolver, "localeResolver");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public static MessageService load(PluginConfiguration configuration, Logger logger) throws IOException {
        Objects.requireNonNull(configuration, "configuration");
        Objects.requireNonNull(logger, "logger");

        Map<String, MessageCatalog> catalogs = new LinkedHashMap<>();
        for (String locale : BUILT_IN_LOCALES) {
            String resourcePath = "lang/" + locale + ".yml";
            try (InputStream input = MessageService.class.getClassLoader().getResourceAsStream(resourcePath)) {
                if (input == null) {
                    throw new IOException("Missing bundled message catalog: " + resourcePath);
                }
                catalogs.put(locale, MessageCatalog.fromYaml(locale, input));
            }
        }
        validateCatalogs(catalogs);

        LocaleResolver resolver = new LocaleResolver(
                configuration.defaultLocale(),
                configuration.useClientLocale(),
                catalogs.keySet(),
                logger
        );
        return new MessageService(catalogs, resolver, logger);
    }

    static void validateCatalogs(Map<String, MessageCatalog> catalogs) throws IOException {
        MessageCatalog reference = catalogs.get("zh_CN");
        if (reference == null) {
            throw new IOException("Missing reference message catalog zh_CN");
        }
        ensureNonBlank(reference);
        for (Map.Entry<String, MessageCatalog> entry : catalogs.entrySet()) {
            MessageCatalog catalog = entry.getValue();
            if (catalog == reference) {
                continue;
            }
            ensureNonBlank(catalog);
            Set<String> missing = new LinkedHashSet<>(reference.keys());
            missing.removeAll(catalog.keys());
            if (!missing.isEmpty()) {
                throw new IOException("Message catalog " + entry.getKey() + " is missing keys: " + missing);
            }
            Set<String> extra = new LinkedHashSet<>(catalog.keys());
            extra.removeAll(reference.keys());
            if (!extra.isEmpty()) {
                throw new IOException("Message catalog " + entry.getKey() + " has unknown keys: " + extra);
            }
            for (String key : reference.keys()) {
                Set<String> expected = placeholders(reference.template(key));
                Set<String> actual = placeholders(catalog.template(key));
                if (!expected.equals(actual)) {
                    throw new IOException("Message placeholders differ for key '" + key + "' in " + entry.getKey());
                }
            }
        }
    }

    private static void ensureNonBlank(MessageCatalog catalog) throws IOException {
        for (String key : catalog.keys()) {
            String value = catalog.template(key);
            if (value == null || value.isBlank()) {
                throw new IOException("Message '" + key + "' in " + catalog.locale() + " is blank");
            }
        }
    }

    static Set<String> placeholders(String template) {
        Set<String> names = new LinkedHashSet<>();
        if (template == null) {
            return names;
        }
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(template);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    public Set<String> supportedLocales() {
        return catalogs.keySet();
    }

    public String defaultLocale() {
        return localeResolver.defaultLocale();
    }

    public String localeFor(CommandSender sender) {
        return localeResolver.resolve(sender);
    }

    public Component render(String localeTag, MessageKey key, Map<String, String> arguments) {
        return renderRaw(localeTag, Objects.requireNonNull(key, "key").key(), arguments);
    }

    public String renderPlain(String localeTag, MessageKey key, Map<String, String> arguments) {
        return PLAIN_TEXT.serialize(render(localeTag, key, arguments));
    }

    public void send(CommandSender sender, MessageKey key, Map<String, String> arguments) {
        sender.sendMessage(render(localeResolver.resolve(sender), key, arguments));
    }

    public void send(CommandSender sender, MessageKey key) {
        send(sender, key, Map.of());
    }

    Component renderRaw(String localeTag, String key, Map<String, String> arguments) {
        Objects.requireNonNull(key, "key");
        Map<String, String> safeArguments = arguments == null ? Map.of() : arguments;
        String template = templateFor(localeTag, key);
        if (template == null) {
            return Component.text(key);
        }

        Matcher matcher = PLACEHOLDER_PATTERN.matcher(template);
        StringBuilder prepared = new StringBuilder();
        TagResolver.Builder resolvers = TagResolver.builder();
        Map<String, Integer> placeholderIndexes = new LinkedHashMap<>();
        while (matcher.find()) {
            String name = matcher.group(1);
            Integer index = placeholderIndexes.get(name);
            if (index == null) {
                index = placeholderIndexes.size();
                placeholderIndexes.put(name, index);
                String value = safeArguments.get(name);
                if (value == null) {
                    warnOnce("argument:" + key + ":" + name,
                            "Missing placeholder argument '" + name + "' for message key '" + key + "'");
                    value = "";
                }
                resolvers.resolver(Placeholder.unparsed("myvoucher_arg_" + index, value));
            }
            matcher.appendReplacement(prepared, Matcher.quoteReplacement("<myvoucher_arg_" + index + ">"));
        }
        matcher.appendTail(prepared);

        try {
            return MINI_MESSAGE.deserialize(prepared.toString(), resolvers.build());
        } catch (RuntimeException e) {
            warnOnce("render:" + key, "Failed to render message key '" + key + "': " + e.getMessage());
            return Component.text(template);
        }
    }

    private String templateFor(String requestedLocale, String key) {
        Set<String> chain = new LinkedHashSet<>();
        if (requestedLocale != null && !requestedLocale.isBlank()) {
            chain.add(requestedLocale);
        }
        chain.add(localeResolver.defaultLocale());
        chain.add(LocaleResolver.FALLBACK_LOCALE);

        for (String locale : chain) {
            MessageCatalog catalog = catalogs.get(locale);
            if (catalog == null) {
                continue;
            }
            String template = catalog.template(key);
            if (template != null) {
                if (!Objects.equals(locale, requestedLocale)) {
                    warnOnce("fallback:" + requestedLocale + ":" + key,
                            "Message key '" + key + "' is missing for locale '" + requestedLocale
                                    + "'; using '" + locale + "'");
                }
                return template;
            }
        }
        warnOnce("missing:" + requestedLocale + ":" + key,
                "Message key '" + key + "' is missing from all catalogs");
        return null;
    }

    private void warnOnce(String warningId, String message) {
        if (warned.add(warningId)) {
            logger.warning(message);
        }
    }
}
