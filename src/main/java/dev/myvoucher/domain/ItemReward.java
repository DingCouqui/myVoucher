package dev.myvoucher.domain;

import java.util.Arrays;
import java.util.Objects;

/**
 * A complete, round-trip-verified item snapshot plus optional provider metadata.
 * The domain deliberately knows nothing about Paper's ItemStack or Bukkit types.
 */
public record ItemReward(
        byte[] itemBlob,
        int itemFormatVersion,
        String providerName,
        String providerItemId,
        String material
) implements RewardItem {

    public ItemReward {
        Objects.requireNonNull(itemBlob, "itemBlob");
        if (itemBlob.length == 0) {
            throw new IllegalArgumentException("itemBlob must not be empty");
        }
        itemBlob = itemBlob.clone();
        if (itemFormatVersion <= 0) {
            throw new IllegalArgumentException("itemFormatVersion must be positive");
        }
        providerName = blankToNull(providerName);
        providerItemId = blankToNull(providerItemId);
        material = blankToNull(material);
        if (providerItemId != null && providerName == null) {
            throw new IllegalArgumentException("providerItemId requires providerName");
        }
    }

    @Override
    public byte[] itemBlob() {
        return itemBlob.clone();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ItemReward that)) {
            return false;
        }
        return itemFormatVersion == that.itemFormatVersion
                && Arrays.equals(itemBlob, that.itemBlob)
                && Objects.equals(providerName, that.providerName)
                && Objects.equals(providerItemId, that.providerItemId)
                && Objects.equals(material, that.material);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(itemFormatVersion, providerName, providerItemId, material);
        return 31 * result + Arrays.hashCode(itemBlob);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
