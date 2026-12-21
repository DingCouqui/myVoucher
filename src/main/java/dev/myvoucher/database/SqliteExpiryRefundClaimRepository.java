package dev.myvoucher.database;

import dev.myvoucher.domain.ExpiryRefundClaim;
import dev.myvoucher.repository.ExpiryRefundClaimRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * SQLite implementation of issuer expiry-refund claims.
 */
public final class SqliteExpiryRefundClaimRepository extends SqliteRepositorySupport
        implements ExpiryRefundClaimRepository {

    private static final String COLUMNS =
            "batch_id, issuer_uuid, remaining_quantity_snapshot, status, created_at, closed_at";

    public SqliteExpiryRefundClaimRepository(DatabaseManager database) {
        super(database);
    }

    @Override
    public Optional<ExpiryRefundClaim> findByBatchId(UUID batchId) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        return database.withConnection(connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM expiry_refund_claims WHERE batch_id = ?")) {
                query.setString(1, dbUuid(batchId));
                try (ResultSet resultSet = query.executeQuery()) {
                    return resultSet.next() ? Optional.of(readRow(resultSet)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<ExpiryRefundClaim> findAll() throws SQLException {
        return database.withConnection(connection -> {
            List<ExpiryRefundClaim> claims = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS
                            + " FROM expiry_refund_claims ORDER BY created_at ASC, batch_id ASC");
                 ResultSet resultSet = query.executeQuery()) {
                while (resultSet.next()) {
                    claims.add(readRow(resultSet));
                }
            }
            return List.copyOf(claims);
        });
    }

    @Override
    public List<ExpiryRefundClaim> findOpenByIssuer(UUID issuerUuid) throws SQLException {
        Objects.requireNonNull(issuerUuid, "issuerUuid");
        return database.withConnection(connection -> {
            List<ExpiryRefundClaim> claims = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM expiry_refund_claims "
                            + "WHERE issuer_uuid = ? AND status = 'OPEN' "
                            + "ORDER BY created_at ASC, batch_id ASC")) {
                query.setString(1, dbUuid(issuerUuid));
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        claims.add(readRow(resultSet));
                    }
                }
            }
            return List.copyOf(claims);
        });
    }

    @Override
    public void insert(ExpiryRefundClaim claim) throws SQLException {
        Objects.requireNonNull(claim, "claim");
        database.withConnection(connection -> {
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO expiry_refund_claims (
                        batch_id, issuer_uuid, remaining_quantity_snapshot,
                        status, created_at, closed_at
                    ) VALUES (?, ?, ?, ?, ?, ?)
                    """)) {
                insert.setString(1, dbUuid(claim.batchId()));
                insert.setString(2, dbUuid(claim.issuerUuid()));
                insert.setInt(3, claim.remainingQuantitySnapshot());
                insert.setString(4, claim.status().name());
                insert.setLong(5, dbMillis(claim.createdAt()));
                setNullableLong(insert, 6,
                        claim.closedAt() == null ? null : dbMillis(claim.closedAt()));
                insert.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public void update(ExpiryRefundClaim claim) throws SQLException {
        Objects.requireNonNull(claim, "claim");
        database.withConnection(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE expiry_refund_claims
                    SET status = ?, closed_at = ?
                    WHERE batch_id = ?
                    """)) {
                update.setString(1, claim.status().name());
                setNullableLong(update, 2,
                        claim.closedAt() == null ? null : dbMillis(claim.closedAt()));
                update.setString(3, dbUuid(claim.batchId()));
                if (update.executeUpdate() != 1) {
                    throw new SQLException("Expiry refund claim not found: " + claim.batchId());
                }
            }
            return null;
        });
    }

    private static ExpiryRefundClaim readRow(ResultSet resultSet) throws SQLException {
        Long closedAt = readNullableLong(resultSet, "closed_at");
        return new ExpiryRefundClaim(
                readUuid(resultSet.getString("batch_id")),
                readUuid(resultSet.getString("issuer_uuid")),
                resultSet.getInt("remaining_quantity_snapshot"),
                ExpiryRefundClaim.Status.valueOf(resultSet.getString("status")),
                readInstant(resultSet.getLong("created_at")),
                closedAt == null ? null : readInstant(closedAt)
        );
    }
}
