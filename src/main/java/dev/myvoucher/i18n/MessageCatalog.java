package dev.myvoucher.i18n;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Read-only message catalog for one canonical locale tag (for example {@code zh_CN} or {@code en_US}).
 */
public final class MessageCatalog {

    private final String locale;
    private final Map<String, String> messages;

    private MessageCatalog(String locale, Map<String, String> messages) {
        this.locale = locale;
        this.messages = Collections.unmodifiableMap(new LinkedHashMap<>(messages));
    }

    public static MessageCatalog fromYaml(String locale, InputStream input) throws IOException {
        Objects.requireNonNull(locale, "locale");
        Objects.requireNonNull(input, "input");
        YamlConfiguration yaml = new YamlConfiguration();
        try (Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            yaml.load(reader);
        } catch (InvalidConfigurationException e) {
            throw new IOException("Invalid message catalog for " + locale, e);
        }

        Map<String, String> messages = new LinkedHashMap<>();
        for (String key : yaml.getKeys(true)) {
            if (yaml.isString(key)) {
                String value = yaml.getString(key);
                if (value != null) {
                    messages.put(key, value);
                }
            }
        }
        return new MessageCatalog(locale, messages);
    }

    public static MessageCatalog of(String locale, Map<String, String> messages) {
        return new MessageCatalog(Objects.requireNonNull(locale, "locale"), Objects.requireNonNull(messages, "messages"));
    }

    public String locale() {
        return locale;
    }

    public Set<String> keys() {
        return messages.keySet();
    }

    public String template(String key) {
        return messages.get(key);
    }
}
