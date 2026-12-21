package dev.myvoucher.database;

import dev.myvoucher.domain.RedemptionClaim;
import dev.myvoucher.repository.RedemptionClaimRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * SQLite implementation of redemption claims and the atomic quota reservation operation.
 */
public final class SqliteRedemptionClaimRepository extends SqliteRepositorySupport
        implements RedemptionClaimRepository {

    private static final String COLUMNS =
            "redemption_id, batch_id, redeemer_uuid, status, created_at, delivered_at";
    private static final String INSERT_CLAIM = """
            INSERT INTO redemption_claims (
                redemption_id, batch_id, redeemer_uuid, status, created_at, delivered_at
            ) VALUES (?, ?, ?, ?, ?, ?)
            """;

    public SqliteRedemptionClaimRepository(DatabaseManager database) {
        super(database);
    }

    @Override
    public Optional<RedemptionClaim> findById(UUID redemptionId) throws SQLException {
        Objects.requireNonNull(redemptionId, "redemptionId");
        return database.withConnection(connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM redemption_claims WHERE redemption_id = ?")) {
                query.setString(1, dbUuid(redemptionId));
                try (ResultSet resultSet = query.executeQuery()) {
                    return resultSet.next() ? Optional.of(readRow(resultSet)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<RedemptionClaim> findByBatchId(UUID batchId) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        return database.withConnection(connection -> {
            List<RedemptionClaim> claims = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM redemption_claims "
                            + "WHERE batch_id = ? ORDER BY created_at ASC, redemption_id ASC")) {
                query.setString(1, dbUuid(batchId));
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
    public void insert(RedemptionClaim claim) throws SQLException {
        Objects.requireNonNull(claim, "claim");
        database.withConnection(connection -> {
            insert(connection, claim);
            return null;
        });
    }

    @Override
    public void update(RedemptionClaim claim) throws SQLException {
        Objects.requireNonNull(claim, "claim");
        database.withConnection(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE redemption_claims
                    SET status = ?, delivered_at = ?
                    WHERE redemption_id = ?
                    """)) {
                update.setString(1, claim.status().name());
                setNullableLong(update, 2,
                        claim.deliveredAt() == null ? null : dbMillis(claim.deliveredAt()));
                update.setString(3, dbUuid(claim.redemptionId()));
                if (update.executeUpdate() != 1) {
                    throw new SQLException("Redemption claim not found: " + claim.redemptionId());
                }
            }
            return null;
        });
    }

    @Override
    public boolean reserveQuotaAndOpenClaim(
            UUID redemptionId, UUID batchId, UUID redeemerUuid, Instant now) throws SQLException {
        Objects.requireNonNull(redemptionId, "redemptionId");
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(redeemerUuid, "redeemerUuid");
        Objects.requireNonNull(now, "now");
        return database.inTransaction(connection -> {
            if (!SqliteVoucherRepository.reserveOneQuota(connection, batchId, redeemerUuid, now)) {
                return false;
            }
            RedemptionClaim claim = RedemptionClaim.open(redemptionId, batchId, redeemerUuid, now);
            insert(connection, claim);
            return true;
        });
    }

    private static void insert(Connection connection, RedemptionClaim claim) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(INSERT_CLAIM)) {
            insert.setString(1, dbUuid(claim.redemptionId()));
            insert.setString(2, dbUuid(claim.batchId()));
            insert.setString(3, dbUuid(claim.redeemerUuid()));
            insert.setString(4, claim.status().name());
            insert.setLong(5, dbMillis(claim.createdAt()));
            setNullableLong(insert, 6,
                    claim.deliveredAt() == null ? null : dbMillis(claim.deliveredAt()));
            insert.executeUpdate();
        }
    }

    private static RedemptionClaim readRow(ResultSet resultSet) throws SQLException {
        Long deliveredAt = readNullableLong(resultSet, "delivered_at");
        return new RedemptionClaim(
                readUuid(resultSet.getString("redemption_id")),
                readUuid(resultSet.getString("batch_id")),
                readUuid(resultSet.getString("redeemer_uuid")),
                RedemptionClaim.Status.valueOf(resultSet.getString("status")),
                readInstant(resultSet.getLong("created_at")),
                deliveredAt == null ? null : readInstant(deliveredAt)
        );
    }
}
