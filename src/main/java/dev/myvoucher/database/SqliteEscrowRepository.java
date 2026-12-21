package dev.myvoucher.database;

import dev.myvoucher.domain.EscrowObligation;
import dev.myvoucher.domain.Money;
import dev.myvoucher.repository.EscrowRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * SQLite implementation of item and currency escrow obligations.
 */
public final class SqliteEscrowRepository extends SqliteRepositorySupport implements EscrowRepository {

    public SqliteEscrowRepository(DatabaseManager database) {
        super(database);
    }

    @Override
    public List<EscrowObligation> findByBatchId(UUID batchId) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        return database.withConnection(connection -> {
            List<EscrowObligation> obligations = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement("""
                    SELECT line_no, outstanding_units
                    FROM escrow_items
                    WHERE batch_id = ?
                    ORDER BY line_no ASC
                    """)) {
                query.setString(1, dbUuid(batchId));
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        obligations.add(new EscrowObligation.Item(
                                batchId,
                                resultSet.getInt("line_no"),
                                resultSet.getInt("outstanding_units")));
                    }
                }
            }
            findCurrency(connection, batchId).ifPresent(obligations::add);
            return List.copyOf(obligations);
        });
    }

    @Override
    public Optional<EscrowObligation.Item> findItem(UUID batchId, int lineNo) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        if (lineNo < 0) {
            throw new IllegalArgumentException("lineNo must not be negative");
        }
        return database.withConnection(connection -> {
            try (PreparedStatement query = connection.prepareStatement("""
                    SELECT outstanding_units
                    FROM escrow_items
                    WHERE batch_id = ? AND line_no = ?
                    """)) {
                query.setString(1, dbUuid(batchId));
                query.setInt(2, lineNo);
                try (ResultSet resultSet = query.executeQuery()) {
                    if (!resultSet.next()) {
                        return Optional.empty();
                    }
                    return Optional.of(new EscrowObligation.Item(
                            batchId, lineNo, resultSet.getInt("outstanding_units")));
                }
            }
        });
    }

    @Override
    public Optional<EscrowObligation.Currency> findCurrency(UUID batchId) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        return database.withConnection(connection -> findCurrency(connection, batchId));
    }

    @Override
    public boolean releaseItem(UUID batchId, int lineNo, int units) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        if (lineNo < 0) {
            throw new IllegalArgumentException("lineNo must not be negative");
        }
        if (units <= 0) {
            throw new IllegalArgumentException("units must be positive");
        }
        return database.withConnection(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE escrow_items
                    SET outstanding_units = outstanding_units - ?
                    WHERE batch_id = ?
                      AND line_no = ?
                      AND outstanding_units >= ?
                    """)) {
                update.setInt(1, units);
                update.setString(2, dbUuid(batchId));
                update.setInt(3, lineNo);
                update.setInt(4, units);
                return update.executeUpdate() == 1;
            }
        });
    }

    @Override
    public boolean releaseCurrency(UUID batchId, Money amount) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("amount must be positive");
        }
        return database.withConnection(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE escrow_currency
                    SET outstanding_minor = outstanding_minor - ?
                    WHERE batch_id = ?
                      AND outstanding_minor >= ?
                      AND EXISTS (
                          SELECT 1 FROM voucher_batches b
                          WHERE b.batch_id = escrow_currency.batch_id
                            AND b.currency_scale = ?
                      )
                    """)) {
                update.setLong(1, amount.minorUnits());
                update.setString(2, dbUuid(batchId));
                update.setLong(3, amount.minorUnits());
                update.setInt(4, amount.scale());
                return update.executeUpdate() == 1;
            }
        });
    }

    private Optional<EscrowObligation.Currency> findCurrency(Connection connection, UUID batchId)
            throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT e.outstanding_minor, b.currency_scale
                FROM escrow_currency e
                JOIN voucher_batches b ON b.batch_id = e.batch_id
                WHERE e.batch_id = ?
                """)) {
            query.setString(1, dbUuid(batchId));
            try (ResultSet resultSet = query.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(new EscrowObligation.Currency(
                        batchId,
                        new Money(resultSet.getLong("outstanding_minor"),
                                resultSet.getInt("currency_scale"))));
            }
        }
    }
}
