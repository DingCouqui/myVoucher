package dev.myvoucher.repository;

import dev.myvoucher.domain.VoucherTransferLog;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/**
 * Append-only boundary for best-effort FREE transfer logs. Missing or failed writes do not affect
 * quotas, escrow or redemption rights.
 */
public interface VoucherTransferLogRepository {

    VoucherTransferLog append(VoucherTransferLog draft) throws SQLException;

    List<VoucherTransferLog> findByBatchId(UUID batchId) throws SQLException;

    List<VoucherTransferLog> findAll() throws SQLException;
}
