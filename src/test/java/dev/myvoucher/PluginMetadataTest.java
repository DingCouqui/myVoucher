package dev.myvoucher;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginMetadataTest {

    @Test
    @SuppressWarnings("unchecked")
    void pluginYamlDeclaresEntryPointVaultDependencyCommandAndPermissions() throws Exception {
        Map<String, Object> root = loadPluginYaml();

        assertEquals("myVoucher", root.get("name"));
        assertEquals("dev.myvoucher.MyVoucherPlugin", root.get("main"));
        assertEquals("26.4", root.get("api-version"));
        assertEquals("0.1.0-SNAPSHOT", root.get("version"));
        assertEquals(List.of("Vault"), root.get("depend"));

        Map<String, Object> commands = (Map<String, Object>) root.get("commands");
        assertEquals(Set.of("myvoucher"), commands.keySet());
        Map<String, Object> myvoucher = (Map<String, Object>) commands.get("myvoucher");
        assertTrue(((String) myvoucher.get("usage")).contains("<command>"));

        Map<String, Object> permissions = (Map<String, Object>) root.get("permissions");
        assertEquals(Set.of(
                "myvoucher.view",
                "myvoucher.redeem",
                "myvoucher.transfer",
                "myvoucher.claim",
                "myvoucher.issue",
                "myvoucher.admin"
        ), permissions.keySet());
        assertEquals(Boolean.TRUE, ((Map<String, Object>) permissions.get("myvoucher.view")).get("default"));
        assertEquals(Boolean.TRUE, ((Map<String, Object>) permissions.get("myvoucher.redeem")).get("default"));
        assertEquals(Boolean.TRUE, ((Map<String, Object>) permissions.get("myvoucher.transfer")).get("default"));
        assertEquals(Boolean.TRUE, ((Map<String, Object>) permissions.get("myvoucher.claim")).get("default"));
        assertEquals("op", ((Map<String, Object>) permissions.get("myvoucher.issue")).get("default"));
        assertEquals("op", ((Map<String, Object>) permissions.get("myvoucher.admin")).get("default"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadPluginYaml() throws Exception {
        try (InputStream input = PluginMetadataTest.class.getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(input, "plugin.yml must be on the test classpath");
            try (InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                return (Map<String, Object>) new Yaml().load(reader);
            }
        }
    }
}
