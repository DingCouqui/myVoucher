package dev.myvoucher.database;

import dev.myvoucher.domain.VoucherTransferLog;
import dev.myvoucher.repository.VoucherTransferLogRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Append-only SQLite storage for best-effort FREE transfer logs.
 */
public final class SqliteVoucherTransferLogRepository extends SqliteRepositorySupport
        implements VoucherTransferLogRepository {

    private static final String COLUMNS =
            "log_id, occurred_at, batch_id, sender_uuid, receiver_uuid, quantity";

    public SqliteVoucherTransferLogRepository(DatabaseManager database) {
        super(database);
    }

    @Override
    public VoucherTransferLog append(VoucherTransferLog draft) throws SQLException {
        Objects.requireNonNull(draft, "draft");
        if (draft.logId() != 0) {
            throw new IllegalArgumentException("append requires a VoucherTransferLog draft with logId 0");
        }
        return database.withConnection(connection -> {
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO voucher_transfer_logs (
                        occurred_at, batch_id, sender_uuid, receiver_uuid, quantity
                    ) VALUES (?, ?, ?, ?, ?)
                    """)) {
                insert.setLong(1, dbMillis(draft.occurredAt()));
                insert.setString(2, dbUuid(draft.batchId()));
                insert.setString(3, dbUuid(draft.senderUuid()));
                insert.setString(4, dbUuid(draft.receiverUuid()));
                insert.setInt(5, draft.quantity());
                insert.executeUpdate();
            }
            try (Statement idQuery = connection.createStatement();
                 ResultSet keys = idQuery.executeQuery("SELECT last_insert_rowid()")) {
                if (!keys.next()) {
                    throw new SQLException("SQLite did not return a transfer log id");
                }
                return new VoucherTransferLog(
                        keys.getLong(1), draft.occurredAt(), draft.batchId(),
                        draft.senderUuid(), draft.receiverUuid(), draft.quantity());
            }
        });
    }

    @Override
    public List<VoucherTransferLog> findByBatchId(UUID batchId) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        return database.withConnection(connection -> {
            List<VoucherTransferLog> logs = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM voucher_transfer_logs "
                            + "WHERE batch_id = ? ORDER BY occurred_at ASC, log_id ASC")) {
                query.setString(1, dbUuid(batchId));
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        logs.add(readRow(resultSet));
                    }
                }
            }
            return List.copyOf(logs);
        });
    }

    @Override
    public List<VoucherTransferLog> findAll() throws SQLException {
        return database.withConnection(connection -> {
            List<VoucherTransferLog> logs = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS
                            + " FROM voucher_transfer_logs ORDER BY occurred_at ASC, log_id ASC");
                 ResultSet resultSet = query.executeQuery()) {
                while (resultSet.next()) {
                    logs.add(readRow(resultSet));
                }
            }
            return List.copyOf(logs);
        });
    }

    private static VoucherTransferLog readRow(ResultSet resultSet) throws SQLException {
        return new VoucherTransferLog(
                resultSet.getLong("log_id"),
                readInstant(resultSet.getLong("occurred_at")),
                readUuid(resultSet.getString("batch_id")),
                readUuid(resultSet.getString("sender_uuid")),
                readUuid(resultSet.getString("receiver_uuid")),
                resultSet.getInt("quantity")
        );
    }
}
