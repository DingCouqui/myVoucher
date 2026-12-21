package dev.myvoucher.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Outstanding obligation backed by the item or currency escrow of one batch.
 */
public sealed interface EscrowObligation permits EscrowObligation.Item, EscrowObligation.Currency {

    UUID batchId();

    boolean isSettled();

    record Item(UUID batchId, int lineNo, int outstandingUnits) implements EscrowObligation {

        public Item {
            Objects.requireNonNull(batchId, "batchId");
            if (lineNo < 0) {
                throw new IllegalArgumentException("lineNo must not be negative");
            }
            if (outstandingUnits < 0) {
                throw new IllegalArgumentException("outstandingUnits must not be negative");
            }
        }

        @Override
        public boolean isSettled() {
            return outstandingUnits == 0;
        }
    }

    record Currency(UUID batchId, Money outstandingAmount) implements EscrowObligation {

        public Currency {
            Objects.requireNonNull(batchId, "batchId");
            Objects.requireNonNull(outstandingAmount, "outstandingAmount");
        }

        @Override
        public boolean isSettled() {
            return outstandingAmount.isZero();
        }
    }
}
