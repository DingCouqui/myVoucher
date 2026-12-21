package dev.myvoucher.economy;

/**
 * myVoucher's boundary to the Vault-hosted economy. T002 exposes only provider identity and
 * capability information; mutating operations will be designed with the recovery journal in T003+.
 */
public interface EconomyService {

    String providerName();

    boolean isAvailable();

    /**
     * Number of decimal places kept by the provider, or {@code -1} when the provider does not round.
     *
     * @return the provider-declared fractional digits
     */
    int fractionalDigits();
}
