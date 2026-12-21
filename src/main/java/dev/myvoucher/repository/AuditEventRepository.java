package dev.myvoucher.repository;

import dev.myvoucher.domain.AuditEvent;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Append-only persistence boundary for immutable audit events.
 */
public interface AuditEventRepository {

    AuditEvent append(AuditEvent draft) throws SQLException;

    Optional<AuditEvent> findById(long eventId) throws SQLException;

    List<AuditEvent> findRecent(int limit) throws SQLException;

    List<AuditEvent> findByTargetTxnId(UUID txnId) throws SQLException;
}
