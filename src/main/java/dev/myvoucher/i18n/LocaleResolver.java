package dev.myvoucher.i18n;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Resolves the locale for a message recipient. Supported tags are canonicalized from their
 * case-insensitive, underscore-normalized form.
 */
public final class LocaleResolver {

    public static final String FALLBACK_LOCALE = "zh_CN";

    private final String defaultLocale;
    private final boolean useClientLocale;
    private final Map<String, String> supportedByNormalizedTag;

    public LocaleResolver(
            String configuredDefaultLocale,
            boolean useClientLocale,
            Set<String> supportedLocales,
            Logger logger
    ) {
        Objects.requireNonNull(configuredDefaultLocale, "configuredDefaultLocale");
        Objects.requireNonNull(supportedLocales, "supportedLocales");
        Objects.requireNonNull(logger, "logger");
        if (supportedLocales.isEmpty()) {
            throw new IllegalArgumentException("At least one locale must be supported");
        }

        Map<String, String> lookup = new LinkedHashMap<>();
        for (String locale : supportedLocales) {
            lookup.put(normalize(locale), locale);
        }
        this.supportedByNormalizedTag = lookup;
        this.useClientLocale = useClientLocale;

        String resolvedDefault = lookup.get(normalize(configuredDefaultLocale));
        if (resolvedDefault == null) {
            String builtInFallback = lookup.get(normalize(FALLBACK_LOCALE));
            resolvedDefault = builtInFallback != null ? builtInFallback : supportedLocales.iterator().next();
            logger.warning("Unsupported language.default-locale '" + configuredDefaultLocale
                    + "'; falling back to '" + resolvedDefault + "'");
        }
        this.defaultLocale = resolvedDefault;
    }

    public String resolve(CommandSender sender) {
        if (useClientLocale && sender instanceof Player player) {
            return resolve(player.locale());
        }
        return defaultLocale;
    }

    public String resolve(Locale locale) {
        if (locale == null) {
            return defaultLocale;
        }
        String exact = supportedByNormalizedTag.get(localeKey(locale));
        if (exact != null) {
            return exact;
        }
        if (locale.getCountry().isEmpty()) {
            String prefix = locale.getLanguage().toLowerCase(Locale.ROOT) + "_";
            for (Map.Entry<String, String> entry : supportedByNormalizedTag.entrySet()) {
                if (entry.getKey().startsWith(prefix)) {
                    return entry.getValue();
                }
            }
        }
        return defaultLocale;
    }

    public String defaultLocale() {
        return defaultLocale;
    }

    private static String localeKey(Locale locale) {
        String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        String country = locale.getCountry().toUpperCase(Locale.ROOT);
        return country.isEmpty() ? language : normalize(language + "_" + country);
    }

    private static String normalize(String tag) {
        return tag.trim().replace('-', '_').toLowerCase(Locale.ROOT);
    }
}
