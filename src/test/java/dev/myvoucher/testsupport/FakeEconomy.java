package dev.myvoucher.testsupport;

import net.milkbowl.vault.economy.Economy;

import java.lang.reflect.Proxy;

/**
 * Minimal Vault Economy stand-in for startup/detection tests. Mutating operations are not implemented.
 */
public final class FakeEconomy {

    private FakeEconomy() {
    }

    public static Economy create(String name, boolean enabled, int fractionalDigits) {
        return (Economy) Proxy.newProxyInstance(
                Economy.class.getClassLoader(),
                new Class<?>[]{Economy.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> name;
                    case "isEnabled" -> enabled;
                    case "fractionalDigits" -> fractionalDigits;
                    case "toString" -> "FakeEconomy[" + name + "]";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
