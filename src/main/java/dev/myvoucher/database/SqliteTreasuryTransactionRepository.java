package dev.myvoucher.database;

import dev.myvoucher.domain.Money;
import dev.myvoucher.domain.TreasuryKind;
import dev.myvoucher.domain.TreasuryStatus;
import dev.myvoucher.domain.TreasuryTransaction;
import dev.myvoucher.repository.TreasuryTransactionRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * SQLite implementation of fee-collection evidence rows.
 */
public final class SqliteTreasuryTransactionRepository extends SqliteRepositorySupport
        implements TreasuryTransactionRepository {

    private static final String COLUMNS = """
            treasury_txn_id, issuance_txn_id, issuer_uuid, amount_minor, currency_scale,
            treasury_kind, treasury_reference, status, vault_evidence, created_at, updated_at
            """;

    public SqliteTreasuryTransactionRepository(DatabaseManager database) {
        super(database);
    }

    @Override
    public Optional<TreasuryTransaction> findById(UUID treasuryTxnId) throws SQLException {
        Objects.requireNonNull(treasuryTxnId, "treasuryTxnId");
        return findOne("treasury_txn_id", treasuryTxnId);
    }

    @Override
    public Optional<TreasuryTransaction> findByIssuanceTxnId(UUID issuanceTxnId) throws SQLException {
        Objects.requireNonNull(issuanceTxnId, "issuanceTxnId");
        return findOne("issuance_txn_id", issuanceTxnId);
    }

    @Override
    public List<TreasuryTransaction> findByStatus(TreasuryStatus status) throws SQLException {
        Objects.requireNonNull(status, "status");
        return database.withConnection(connection -> {
            List<TreasuryTransaction> transactions = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM treasury_transactions "
                            + "WHERE status = ? ORDER BY updated_at ASC, treasury_txn_id ASC")) {
                query.setString(1, status.name());
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        transactions.add(readRow(resultSet));
                    }
                }
            }
            return List.copyOf(transactions);
        });
    }

    @Override
    public void insert(TreasuryTransaction transaction) throws SQLException {
        Objects.requireNonNull(transaction, "transaction");
        database.withConnection(connection -> {
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO treasury_transactions (
                        treasury_txn_id, issuance_txn_id, issuer_uuid, amount_minor, currency_scale,
                        treasury_kind, treasury_reference, status, vault_evidence, created_at, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                insert.setString(1, dbUuid(transaction.treasuryTxnId()));
                insert.setString(2, dbUuid(transaction.issuanceTxnId()));
                insert.setString(3, dbUuid(transaction.issuerUuid()));
                insert.setLong(4, transaction.amount().minorUnits());
                insert.setInt(5, transaction.amount().scale());
                insert.setString(6, transaction.treasuryKind().name());
                insert.setString(7, transaction.treasuryReference());
                insert.setString(8, transaction.status().name());
                setNullableText(insert, 9, transaction.vaultEvidence());
                insert.setLong(10, dbMillis(transaction.createdAt()));
                insert.setLong(11, dbMillis(transaction.updatedAt()));
                insert.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public void update(TreasuryTransaction transaction) throws SQLException {
        Objects.requireNonNull(transaction, "transaction");
        database.withConnection(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE treasury_transactions
                    SET status = ?, vault_evidence = ?, updated_at = ?
                    WHERE treasury_txn_id = ?
                    """)) {
                update.setString(1, transaction.status().name());
                setNullableText(update, 2, transaction.vaultEvidence());
                update.setLong(3, dbMillis(transaction.updatedAt()));
                update.setString(4, dbUuid(transaction.treasuryTxnId()));
                if (update.executeUpdate() != 1) {
                    throw new SQLException(
                            "Treasury transaction not found: " + transaction.treasuryTxnId());
                }
            }
            return null;
        });
    }

    private Optional<TreasuryTransaction> findOne(String column, UUID id) throws SQLException {
        return database.withConnection(connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM treasury_transactions WHERE " + column + " = ?")) {
                query.setString(1, dbUuid(id));
                try (ResultSet resultSet = query.executeQuery()) {
                    return resultSet.next() ? Optional.of(readRow(resultSet)) : Optional.empty();
                }
            }
        });
    }

    private static TreasuryTransaction readRow(ResultSet resultSet) throws SQLException {
        return new TreasuryTransaction(
                readUuid(resultSet.getString("treasury_txn_id")),
                readUuid(resultSet.getString("issuance_txn_id")),
                readUuid(resultSet.getString("issuer_uuid")),
                new Money(resultSet.getLong("amount_minor"), resultSet.getInt("currency_scale")),
                TreasuryKind.valueOf(resultSet.getString("treasury_kind")),
                resultSet.getString("treasury_reference"),
                TreasuryStatus.valueOf(resultSet.getString("status")),
                resultSet.getString("vault_evidence"),
                readInstant(resultSet.getLong("created_at")),
                readInstant(resultSet.getLong("updated_at"))
        );
    }
}
