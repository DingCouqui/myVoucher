package dev.myvoucher.database;

import dev.myvoucher.domain.StepStatus;
import dev.myvoucher.domain.VoucherTransaction;
import dev.myvoucher.domain.VoucherTransactionState;
import dev.myvoucher.domain.VoucherTransactionStep;
import dev.myvoucher.domain.VoucherTransactionType;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteVoucherTransactionRepositoryTest extends RepositoryTestBase {

    private static final Instant CREATED = Instant.parse("2026-01-02T03:04:05.123Z");

    @Test
    void transactionHeaderRoundTripsAndMutableColumnsUpdate() throws Exception {
        UUID txnId = uuid(301);
        UUID batchId = uuid(302);
        UUID actor = uuid(303);
        VoucherTransaction created = VoucherTransaction.create(
                txnId, VoucherTransactionType.ISSUE, batchId, actor, CREATED);
        repositories.transactions().insert(created);

        assertEquals(created, repositories.transactions().findById(txnId).orElseThrow());
        assertEquals(List.of(created), repositories.transactions().findByBatchId(batchId));
        assertEquals(List.of(created), repositories.transactions().findByState(VoucherTransactionState.CREATED));
        assertEquals(List.of(created), repositories.transactions().findAll());

        VoucherTransaction progressed = created
                .withState(VoucherTransactionState.IN_PROGRESS, CREATED.plusSeconds(1), null)
                .withManualRetryUsed(CREATED.plusSeconds(2))
                .withState(VoucherTransactionState.RECOVERY_REQUIRED, CREATED.plusSeconds(3), " VAULT_TIMEOUT ");
        repositories.transactions().update(progressed);
        assertEquals(progressed, repositories.transactions().findById(txnId).orElseThrow());
        assertTrue(repositories.transactions().findByState(VoucherTransactionState.CREATED).isEmpty());
        assertEquals(List.of(progressed),
                repositories.transactions().findByState(VoucherTransactionState.RECOVERY_REQUIRED));

        VoucherTransaction noActor = new VoucherTransaction(
                uuid(304), VoucherTransactionType.EXPIRE, VoucherTransactionState.COMPLETED,
                batchId, null, false, CREATED, CREATED, null);
        repositories.transactions().insert(noActor);
        assertEquals(noActor, repositories.transactions().findById(noActor.txnId()).orElseThrow());
        assertThrows(SQLException.class, () -> repositories.transactions().insert(created));
    }

    @Test
    void stepsRoundTripEvidenceAndEnforceKeys() throws Exception {
        UUID txnId = uuid(310);
        VoucherTransaction transaction = VoucherTransaction.create(
                txnId, VoucherTransactionType.REDEEM, uuid(311), uuid(312), CREATED);
        repositories.transactions().insert(transaction);
        VoucherTransactionStep snapshot = new VoucherTransactionStep(
                txnId, 0, "SNAPSHOT", StepStatus.PENDING, null, CREATED);
        VoucherTransactionStep consume = new VoucherTransactionStep(
                txnId, 1, "CONSUME_VOUCHER", StepStatus.STARTED, new byte[]{1, 2, 3}, CREATED.plusMillis(100));
        repositories.transactions().insertStep(snapshot);
        repositories.transactions().insertStep(consume);

        assertEquals(List.of(snapshot, consume), repositories.transactions().findSteps(txnId));
        VoucherTransactionStep loaded = repositories.transactions().findStep(txnId, 1).orElseThrow();
        assertEquals(consume, loaded);
        byte[] returnedEvidence = loaded.evidence();
        returnedEvidence[0] = 99;
        assertEquals(consume, repositories.transactions().findStep(txnId, 1).orElseThrow());

        VoucherTransactionStep done = snapshot.withStatus(
                StepStatus.DONE, new byte[]{9, 8, 7}, CREATED.plusSeconds(1));
        repositories.transactions().updateStep(done);
        assertEquals(done, repositories.transactions().findStep(txnId, 0).orElseThrow());
        assertEquals(consume, repositories.transactions().findStep(txnId, 1).orElseThrow());

        assertThrows(SQLException.class, () -> repositories.transactions().insertStep(snapshot));
        assertThrows(SQLException.class, () -> repositories.transactions().insertStep(
                new VoucherTransactionStep(txnId, 2, "SNAPSHOT", StepStatus.PENDING, null, CREATED)));
        assertThrows(SQLException.class, () -> repositories.transactions().insertStep(
                new VoucherTransactionStep(uuid(399), 0, "ORPHAN", StepStatus.PENDING, null, CREATED)));
    }

    private static UUID uuid(int suffix) {
        return UUID.fromString("00000000-0000-0000-0000-" + String.format("%012d", suffix));
    }
}
