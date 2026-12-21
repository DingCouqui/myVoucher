package dev.myvoucher.database;

import dev.myvoucher.domain.AuditEvent;
import dev.myvoucher.repository.AuditEventRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Append-only SQLite audit repository. No update or delete operation is exposed.
 */
public final class SqliteAuditEventRepository extends SqliteRepositorySupport
        implements AuditEventRepository {

    private static final String COLUMNS = """
            event_id, occurred_at, actor_uuid, action, target_txn_id,
            target_batch_id, reason, result_summary
            """;

    public SqliteAuditEventRepository(DatabaseManager database) {
        super(database);
    }

    @Override
    public AuditEvent append(AuditEvent draft) throws SQLException {
        Objects.requireNonNull(draft, "draft");
        if (draft.eventId() != 0) {
            throw new IllegalArgumentException("append requires an AuditEvent draft with eventId 0");
        }
        return database.withConnection(connection -> {
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO audit_events (
                        occurred_at, actor_uuid, action, target_txn_id,
                        target_batch_id, reason, result_summary
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    """)) {
                insert.setLong(1, dbMillis(draft.occurredAt()));
                setNullableText(insert, 2, dbUuid(draft.actorUuid()));
                insert.setString(3, draft.action());
                setNullableText(insert, 4, dbUuid(draft.targetTxnId()));
                setNullableText(insert, 5, dbUuid(draft.targetBatchId()));
                setNullableText(insert, 6, draft.reason());
                setNullableText(insert, 7, draft.resultSummary());
                insert.executeUpdate();
            }
            try (Statement idQuery = connection.createStatement();
                 ResultSet keys = idQuery.executeQuery("SELECT last_insert_rowid()")) {
                if (!keys.next()) {
                    throw new SQLException("SQLite did not return an audit event id");
                }
                long id = keys.getLong(1);
                return new AuditEvent(
                        id,
                        draft.occurredAt(),
                        draft.actorUuid(),
                        draft.action(),
                        draft.targetTxnId(),
                        draft.targetBatchId(),
                        draft.reason(),
                        draft.resultSummary()
                );
            }
        });
    }

    @Override
    public Optional<AuditEvent> findById(long eventId) throws SQLException {
        if (eventId <= 0) {
            return Optional.empty();
        }
        return database.withConnection(connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM audit_events WHERE event_id = ?")) {
                query.setLong(1, eventId);
                try (ResultSet resultSet = query.executeQuery()) {
                    return resultSet.next() ? Optional.of(readRow(resultSet)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<AuditEvent> findRecent(int limit) throws SQLException {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive");
        }
        return database.withConnection(connection -> {
            List<AuditEvent> events = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS
                            + " FROM audit_events ORDER BY occurred_at DESC, event_id DESC LIMIT ?")) {
                query.setInt(1, limit);
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        events.add(readRow(resultSet));
                    }
                }
            }
            return List.copyOf(events);
        });
    }

    @Override
    public List<AuditEvent> findByTargetTxnId(UUID txnId) throws SQLException {
        Objects.requireNonNull(txnId, "txnId");
        return database.withConnection(connection -> {
            List<AuditEvent> events = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM audit_events "
                            + "WHERE target_txn_id = ? ORDER BY occurred_at ASC, event_id ASC")) {
                query.setString(1, dbUuid(txnId));
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        events.add(readRow(resultSet));
                    }
                }
            }
            return List.copyOf(events);
        });
    }

    private static AuditEvent readRow(ResultSet resultSet) throws SQLException {
        return new AuditEvent(
                resultSet.getLong("event_id"),
                readInstant(resultSet.getLong("occurred_at")),
                readUuid(resultSet.getString("actor_uuid")),
                resultSet.getString("action"),
                readUuid(resultSet.getString("target_txn_id")),
                readUuid(resultSet.getString("target_batch_id")),
                resultSet.getString("reason"),
                resultSet.getString("result_summary")
        );
    }
}
