package dev.myvoucher.database;

import dev.myvoucher.domain.AuditEvent;
import dev.myvoucher.domain.CurrencyReward;
import dev.myvoucher.domain.Money;
import dev.myvoucher.domain.RewardBundle;
import dev.myvoucher.domain.TreasuryKind;
import dev.myvoucher.domain.TreasuryStatus;
import dev.myvoucher.domain.TreasuryTransaction;
import dev.myvoucher.domain.VoucherBatch;
import dev.myvoucher.domain.VoucherMode;
import dev.myvoucher.domain.VoucherTransaction;
import dev.myvoucher.domain.VoucherTransactionType;
import dev.myvoucher.domain.VoucherTransferLog;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteSupportRepositoriesTest extends RepositoryTestBase {

    private static final Instant CREATED = Instant.parse("2026-01-03T04:05:06.123Z");

    @Test
    void treasuryEvidenceRoundTripsAndRejectsDuplicateIssuanceLink() throws Exception {
        UUID txnId = uuid(401);
        UUID issuer = uuid(402);
        repositories.transactions().insert(VoucherTransaction.create(
                txnId, VoucherTransactionType.ISSUE, uuid(403), issuer, CREATED));
        UUID treasuryId = uuid(404);
        TreasuryTransaction pending = TreasuryTransaction.pending(
                treasuryId, txnId, issuer, new Money(1000, 2),
                TreasuryKind.BANK, "bank-main", CREATED);
        repositories.treasuryTransactions().insert(pending);

        assertEquals(pending, repositories.treasuryTransactions().findById(treasuryId).orElseThrow());
        assertEquals(pending, repositories.treasuryTransactions()
                .findByIssuanceTxnId(txnId).orElseThrow());
        assertEquals(List.of(pending),
                repositories.treasuryTransactions().findByStatus(TreasuryStatus.PENDING));

        TreasuryTransaction confirmed = pending.withStatus(
                TreasuryStatus.CONFIRMED, "{\"success\":true,\"amount\":10.00}", CREATED.plusSeconds(5));
        repositories.treasuryTransactions().update(confirmed);
        assertEquals(confirmed, repositories.treasuryTransactions().findById(treasuryId).orElseThrow());
        assertTrue(repositories.treasuryTransactions().findByStatus(TreasuryStatus.PENDING).isEmpty());
        assertEquals(List.of(confirmed),
                repositories.treasuryTransactions().findByStatus(TreasuryStatus.CONFIRMED));

        TreasuryTransaction duplicateLink = TreasuryTransaction.pending(
                uuid(405), txnId, issuer, new Money(1000, 2),
                TreasuryKind.PLAYER, uuid(406).toString(), CREATED);
        assertThrows(SQLException.class,
                () -> repositories.treasuryTransactions().insert(duplicateLink));
        assertEquals(confirmed, repositories.treasuryTransactions().findById(treasuryId).orElseThrow());
    }

    @Test
    void auditEventsAreAppendOnlyAndQueriedByTimeAndTarget() throws Exception {
        UUID actor = uuid(411);
        UUID txnId = uuid(412);
        UUID batchId = uuid(413);
        AuditEvent firstDraft = AuditEvent.draft(
                CREATED, actor, "ADMIN_RECOVERY_RETRY", txnId, batchId,
                "operator confirmed preconditions", "authorized one retry");
        AuditEvent first = repositories.auditEvents().append(firstDraft);
        assertTrue(first.eventId() > 0);
        assertEquals(firstDraft.occurredAt(), first.occurredAt());
        assertEquals(firstDraft.action(), first.action());
        assertEquals(first, repositories.auditEvents().findById(first.eventId()).orElseThrow());

        AuditEvent secondDraft = AuditEvent.draft(
                CREATED.plusSeconds(10), null, "SYSTEM_SCAN", txnId, null,
                "startup", "uncertain step remains frozen");
        AuditEvent second = repositories.auditEvents().append(secondDraft);
        assertTrue(second.eventId() > first.eventId());
        assertNull(second.actorUuid());
        assertEquals(List.of(second), repositories.auditEvents().findRecent(1));
        assertEquals(List.of(first, second), repositories.auditEvents().findByTargetTxnId(txnId));
        assertThrows(IllegalArgumentException.class, () -> repositories.auditEvents().append(first));
    }

    @Test
    void transferLogsAreAppendOnlyAndScopedToBatch() throws Exception {
        UUID batchId = uuid(420);
        VoucherBatch batch = VoucherBatch.issue(
                batchId, uuid(421), uuid(422), VoucherMode.FREE, null,
                new RewardBundle(List.of(new CurrencyReward(new Money(100, 2)))),
                5, 2, CREATED, null);
        repositories.vouchers().activateBatch(batch);
        UUID sender = uuid(423);
        UUID receiver = uuid(424);

        VoucherTransferLog firstDraft = VoucherTransferLog.draft(
                CREATED.plusSeconds(1), batchId, sender, receiver, 2);
        VoucherTransferLog first = repositories.transferLogs().append(firstDraft);
        VoucherTransferLog secondDraft = VoucherTransferLog.draft(
                CREATED.plusSeconds(2), batchId, receiver, sender, 1);
        VoucherTransferLog second = repositories.transferLogs().append(secondDraft);
        assertTrue(first.logId() > 0 && second.logId() > first.logId());
        assertEquals(List.of(first, second), repositories.transferLogs().findByBatchId(batchId));
        assertEquals(List.of(first, second), repositories.transferLogs().findAll());
        assertThrows(IllegalArgumentException.class, () -> repositories.transferLogs().append(first));

        assertThrows(SQLException.class, () -> repositories.transferLogs().append(
                VoucherTransferLog.draft(CREATED, uuid(499), sender, receiver, 1)));
    }

    @Test
    void settingsSupportGetSetUpsertListDelete() throws Exception {
        assertTrue(repositories.settings().get("fees.enabled").isEmpty());
        assertTrue(repositories.settings().findAll().isEmpty());

        repositories.settings().set("fees.enabled", "true", CREATED);
        repositories.settings().set("fees.per-voucher", "10.00", CREATED.plusSeconds(1));
        assertEquals("true", repositories.settings().get(" fees.enabled ").orElseThrow());
        assertEquals(Map.of(
                "fees.enabled", "true",
                "fees.per-voucher", "10.00"
        ), repositories.settings().findAll());

        repositories.settings().set("fees.enabled", "false", CREATED.plusSeconds(2));
        assertEquals("false", repositories.settings().get("fees.enabled").orElseThrow());
        assertTrue(repositories.settings().delete("fees.per-voucher"));
        assertFalse(repositories.settings().delete("fees.per-voucher"));
        assertEquals(Map.of("fees.enabled", "false"), repositories.settings().findAll());
        assertThrows(IllegalArgumentException.class,
                () -> repositories.settings().set("  ", "value", CREATED));
    }

    private static UUID uuid(int suffix) {
        return UUID.fromString("00000000-0000-0000-0000-" + String.format("%012d", suffix));
    }
}
