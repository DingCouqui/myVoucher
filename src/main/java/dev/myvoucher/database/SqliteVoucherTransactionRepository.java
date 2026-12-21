package dev.myvoucher.database;

import dev.myvoucher.domain.StepStatus;
import dev.myvoucher.domain.VoucherTransaction;
import dev.myvoucher.domain.VoucherTransactionState;
import dev.myvoucher.domain.VoucherTransactionStep;
import dev.myvoucher.domain.VoucherTransactionType;
import dev.myvoucher.repository.VoucherTransactionRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * SQLite implementation of transaction headers and write-ahead step evidence.
 */
public final class SqliteVoucherTransactionRepository extends SqliteRepositorySupport
        implements VoucherTransactionRepository {

    private static final String TRANSACTION_COLUMNS = """
            txn_id, type, state, batch_id, actor_uuid,
            manual_retry_used, created_at, updated_at, error_code
            """;
    private static final String STEP_COLUMNS =
            "txn_id, step_no, step_name, status, evidence, updated_at";

    public SqliteVoucherTransactionRepository(DatabaseManager database) {
        super(database);
    }

    @Override
    public Optional<VoucherTransaction> findById(UUID txnId) throws SQLException {
        Objects.requireNonNull(txnId, "txnId");
        return database.withConnection(connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + TRANSACTION_COLUMNS + " FROM voucher_transactions WHERE txn_id = ?")) {
                query.setString(1, dbUuid(txnId));
                try (ResultSet resultSet = query.executeQuery()) {
                    return resultSet.next() ? Optional.of(readTransaction(resultSet)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<VoucherTransaction> findByBatchId(UUID batchId) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        return database.withConnection(connection -> {
            List<VoucherTransaction> transactions = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + TRANSACTION_COLUMNS + " FROM voucher_transactions "
                            + "WHERE batch_id = ? ORDER BY created_at ASC, txn_id ASC")) {
                query.setString(1, dbUuid(batchId));
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        transactions.add(readTransaction(resultSet));
                    }
                }
            }
            return List.copyOf(transactions);
        });
    }

    @Override
    public List<VoucherTransaction> findByState(VoucherTransactionState state) throws SQLException {
        Objects.requireNonNull(state, "state");
        return database.withConnection(connection -> {
            List<VoucherTransaction> transactions = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + TRANSACTION_COLUMNS + " FROM voucher_transactions "
                            + "WHERE state = ? ORDER BY updated_at ASC, txn_id ASC")) {
                query.setString(1, state.name());
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        transactions.add(readTransaction(resultSet));
                    }
                }
            }
            return List.copyOf(transactions);
        });
    }

    @Override
    public List<VoucherTransaction> findAll() throws SQLException {
        return database.withConnection(connection -> {
            List<VoucherTransaction> transactions = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + TRANSACTION_COLUMNS
                            + " FROM voucher_transactions ORDER BY created_at DESC, txn_id ASC");
                 ResultSet resultSet = query.executeQuery()) {
                while (resultSet.next()) {
                    transactions.add(readTransaction(resultSet));
                }
            }
            return List.copyOf(transactions);
        });
    }

    @Override
    public void insert(VoucherTransaction transaction) throws SQLException {
        Objects.requireNonNull(transaction, "transaction");
        database.withConnection(connection -> {
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO voucher_transactions (
                        txn_id, type, state, batch_id, actor_uuid,
                        manual_retry_used, created_at, updated_at, error_code
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                insert.setString(1, dbUuid(transaction.txnId()));
                insert.setString(2, transaction.type().name());
                insert.setString(3, transaction.state().name());
                insert.setString(4, dbUuid(transaction.batchId()));
                setNullableText(insert, 5, dbUuid(transaction.actorUuid()));
                insert.setInt(6, transaction.manualRetryUsed() ? 1 : 0);
                insert.setLong(7, dbMillis(transaction.createdAt()));
                insert.setLong(8, dbMillis(transaction.updatedAt()));
                setNullableText(insert, 9, transaction.errorCode());
                insert.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public void update(VoucherTransaction transaction) throws SQLException {
        Objects.requireNonNull(transaction, "transaction");
        database.withConnection(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE voucher_transactions
                    SET state = ?, manual_retry_used = ?, updated_at = ?, error_code = ?
                    WHERE txn_id = ?
                    """)) {
                update.setString(1, transaction.state().name());
                update.setInt(2, transaction.manualRetryUsed() ? 1 : 0);
                update.setLong(3, dbMillis(transaction.updatedAt()));
                setNullableText(update, 4, transaction.errorCode());
                update.setString(5, dbUuid(transaction.txnId()));
                if (update.executeUpdate() != 1) {
                    throw new SQLException("Voucher transaction not found: " + transaction.txnId());
                }
            }
            return null;
        });
    }

    @Override
    public List<VoucherTransactionStep> findSteps(UUID txnId) throws SQLException {
        Objects.requireNonNull(txnId, "txnId");
        return database.withConnection(connection -> {
            List<VoucherTransactionStep> steps = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + STEP_COLUMNS + " FROM voucher_transaction_steps "
                            + "WHERE txn_id = ? ORDER BY step_no ASC")) {
                query.setString(1, dbUuid(txnId));
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        steps.add(readStep(resultSet));
                    }
                }
            }
            return List.copyOf(steps);
        });
    }

    @Override
    public Optional<VoucherTransactionStep> findStep(UUID txnId, int stepNo) throws SQLException {
        Objects.requireNonNull(txnId, "txnId");
        if (stepNo < 0) {
            throw new IllegalArgumentException("stepNo must not be negative");
        }
        return database.withConnection(connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + STEP_COLUMNS + " FROM voucher_transaction_steps "
                            + "WHERE txn_id = ? AND step_no = ?")) {
                query.setString(1, dbUuid(txnId));
                query.setInt(2, stepNo);
                try (ResultSet resultSet = query.executeQuery()) {
                    return resultSet.next() ? Optional.of(readStep(resultSet)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public void insertStep(VoucherTransactionStep step) throws SQLException {
        Objects.requireNonNull(step, "step");
        database.withConnection(connection -> {
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO voucher_transaction_steps (
                        txn_id, step_no, step_name, status, evidence, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?)
                    """)) {
                insert.setString(1, dbUuid(step.txnId()));
                insert.setInt(2, step.stepNo());
                insert.setString(3, step.stepName());
                insert.setString(4, step.status().name());
                byte[] evidence = step.evidence();
                if (evidence == null) {
                    insert.setNull(5, Types.BLOB);
                } else {
                    insert.setBytes(5, evidence);
                }
                insert.setLong(6, dbMillis(step.updatedAt()));
                insert.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public void updateStep(VoucherTransactionStep step) throws SQLException {
        Objects.requireNonNull(step, "step");
        database.withConnection(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE voucher_transaction_steps
                    SET status = ?, evidence = ?, updated_at = ?
                    WHERE txn_id = ? AND step_no = ?
                    """)) {
                update.setString(1, step.status().name());
                byte[] evidence = step.evidence();
                if (evidence == null) {
                    update.setNull(2, Types.BLOB);
                } else {
                    update.setBytes(2, evidence);
                }
                update.setLong(3, dbMillis(step.updatedAt()));
                update.setString(4, dbUuid(step.txnId()));
                update.setInt(5, step.stepNo());
                if (update.executeUpdate() != 1) {
                    throw new SQLException("Voucher transaction step not found: "
                            + step.txnId() + "#" + step.stepNo());
                }
            }
            return null;
        });
    }

    private static VoucherTransaction readTransaction(ResultSet resultSet) throws SQLException {
        return new VoucherTransaction(
                readUuid(resultSet.getString("txn_id")),
                VoucherTransactionType.valueOf(resultSet.getString("type")),
                VoucherTransactionState.valueOf(resultSet.getString("state")),
                readUuid(resultSet.getString("batch_id")),
                readUuid(resultSet.getString("actor_uuid")),
                resultSet.getInt("manual_retry_used") != 0,
                readInstant(resultSet.getLong("created_at")),
                readInstant(resultSet.getLong("updated_at")),
                resultSet.getString("error_code")
        );
    }

    private static VoucherTransactionStep readStep(ResultSet resultSet) throws SQLException {
        return new VoucherTransactionStep(
                readUuid(resultSet.getString("txn_id")),
                resultSet.getInt("step_no"),
                resultSet.getString("step_name"),
                StepStatus.valueOf(resultSet.getString("status")),
                resultSet.getBytes("evidence"),
                readInstant(resultSet.getLong("updated_at"))
        );
    }
}
