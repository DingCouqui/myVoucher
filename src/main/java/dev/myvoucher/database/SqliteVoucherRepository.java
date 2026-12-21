package dev.myvoucher.database;

import dev.myvoucher.domain.BatchStatus;
import dev.myvoucher.domain.CurrencyReward;
import dev.myvoucher.domain.ItemReward;
import dev.myvoucher.domain.Money;
import dev.myvoucher.domain.RewardBundle;
import dev.myvoucher.domain.RewardItem;
import dev.myvoucher.domain.VoucherBatch;
import dev.myvoucher.domain.VoucherMode;
import dev.myvoucher.repository.VoucherRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * SQLite implementation of batch terms, reward definitions and their initial escrow rows.
 */
public final class SqliteVoucherRepository extends SqliteRepositorySupport implements VoucherRepository {

    private static final String BATCH_COLUMNS = """
            batch_id, issuance_txn_id, issuer_uuid, mode, bound_uuid,
            total_quantity, redeemed_quantity, remaining_quantity, status,
            currency_scale, created_at, expires_at
            """;
    private static final String INSERT_BATCH = """
            INSERT INTO voucher_batches (
                batch_id, issuance_txn_id, issuer_uuid, mode, bound_uuid,
                total_quantity, redeemed_quantity, remaining_quantity, status,
                currency_scale, created_at, expires_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
    private static final String INSERT_REWARD = """
            INSERT INTO voucher_rewards (
                batch_id, line_no, kind, item_blob, item_format_version,
                item_provider_name, item_provider_item_id, item_material, amount_minor
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
    private static final String RESERVE_ONE_QUOTA = """
            UPDATE voucher_batches
            SET remaining_quantity = remaining_quantity - 1,
                redeemed_quantity = redeemed_quantity + 1
            WHERE batch_id = ?
              AND status = 'ACTIVE'
              AND remaining_quantity > 0
              AND (expires_at IS NULL OR expires_at > ?)
              AND (mode = 'FREE' OR bound_uuid = ?)
            """;

    public SqliteVoucherRepository(DatabaseManager database) {
        super(database);
    }

    @Override
    public void activateBatch(VoucherBatch batch) throws SQLException {
        Objects.requireNonNull(batch, "batch");
        if (batch.status() != BatchStatus.ACTIVE
                || batch.redeemedQuantity() != 0
                || batch.remainingQuantity() != batch.totalQuantity()) {
            throw new IllegalArgumentException(
                    "activateBatch requires a fresh ACTIVE batch with zero redeemed quantity");
        }
        database.inTransaction(connection -> {
            insertBatch(connection, batch);
            insertRewardsAndInitialEscrow(connection, batch);
            return null;
        });
    }

    @Override
    public Optional<VoucherBatch> findById(UUID batchId) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        return database.withConnection(connection -> findOne(connection, "batch_id", batchId));
    }

    @Override
    public Optional<VoucherBatch> findByIssuanceTxnId(UUID issuanceTxnId) throws SQLException {
        Objects.requireNonNull(issuanceTxnId, "issuanceTxnId");
        return database.withConnection(
                connection -> findOne(connection, "issuance_txn_id", issuanceTxnId));
    }

    @Override
    public List<VoucherBatch> findByIssuer(UUID issuerUuid) throws SQLException {
        Objects.requireNonNull(issuerUuid, "issuerUuid");
        return database.withConnection(connection -> {
            List<VoucherBatch> batches = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT " + BATCH_COLUMNS + " FROM voucher_batches "
                            + "WHERE issuer_uuid = ? ORDER BY created_at DESC, batch_id ASC")) {
                query.setString(1, dbUuid(issuerUuid));
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        batches.add(hydrate(connection, readRow(resultSet)));
                    }
                }
            }
            return List.copyOf(batches);
        });
    }

    @Override
    public List<VoucherBatch> findAll() throws SQLException {
        return database.withConnection(connection -> {
            List<VoucherBatch> batches = new ArrayList<>();
            try (Statement query = connection.createStatement();
                 ResultSet resultSet = query.executeQuery(
                         "SELECT " + BATCH_COLUMNS
                                 + " FROM voucher_batches ORDER BY created_at DESC, batch_id ASC")) {
                while (resultSet.next()) {
                    batches.add(hydrate(connection, readRow(resultSet)));
                }
            }
            return List.copyOf(batches);
        });
    }

    @Override
    public boolean reserveOneQuota(UUID batchId, UUID redeemerUuid, Instant now) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(redeemerUuid, "redeemerUuid");
        Objects.requireNonNull(now, "now");
        return database.withConnection(connection ->
                reserveOneQuota(connection, batchId, redeemerUuid, now));
    }

    static boolean reserveOneQuota(Connection connection, UUID batchId, UUID redeemerUuid, Instant now)
            throws SQLException {
        try (PreparedStatement update = connection.prepareStatement(RESERVE_ONE_QUOTA)) {
            update.setString(1, dbUuid(batchId));
            update.setLong(2, dbMs(now));
            update.setString(3, dbUuid(redeemerUuid));
            return update.executeUpdate() == 1;
        }
    }

    @Override
    public boolean expireIfDue(UUID batchId, Instant now) throws SQLException {
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(now, "now");
        return database.withConnection(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE voucher_batches
                    SET status = 'EXPIRED'
                    WHERE batch_id = ?
                      AND status = 'ACTIVE'
                      AND expires_at IS NOT NULL
                      AND expires_at <= ?
                    """)) {
                update.setString(1, dbUuid(batchId));
                update.setLong(2, dbMs(now));
                return update.executeUpdate() == 1;
            }
        });
    }

    @Override
    public List<UUID> findDueBatchIds(Instant now) throws SQLException {
        Objects.requireNonNull(now, "now");
        return database.withConnection(connection -> {
            List<UUID> ids = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement("""
                    SELECT batch_id FROM voucher_batches
                    WHERE status = 'ACTIVE' AND expires_at IS NOT NULL AND expires_at <= ?
                    ORDER BY expires_at ASC, batch_id ASC
                    """)) {
                query.setLong(1, dbMs(now));
                try (ResultSet resultSet = query.executeQuery()) {
                    while (resultSet.next()) {
                        ids.add(readUuid(resultSet.getString(1)));
                    }
                }
            }
            return List.copyOf(ids);
        });
    }

    private static long dbMs(Instant instant) {
        return instant.toEpochMilli();
    }

    private void insertBatch(Connection connection, VoucherBatch batch) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(INSERT_BATCH)) {
            insert.setString(1, dbUuid(batch.batchId()));
            insert.setString(2, dbUuid(batch.issuanceTxnId()));
            insert.setString(3, dbUuid(batch.issuerUuid()));
            insert.setString(4, batch.mode().name());
            setNullableText(insert, 5, dbUuid(batch.boundUuid()));
            insert.setInt(6, batch.totalQuantity());
            insert.setInt(7, batch.redeemedQuantity());
            insert.setInt(8, batch.remainingQuantity());
            insert.setString(9, batch.status().name());
            insert.setInt(10, batch.currencyScale());
            insert.setLong(11, dbMs(batch.createdAt()));
            setNullableLong(insert, 12, batch.expiresAt() == null ? null : dbMs(batch.expiresAt()));
            insert.executeUpdate();
        }
    }

    private void insertRewardsAndInitialEscrow(Connection connection, VoucherBatch batch)
            throws SQLException {
        try (PreparedStatement insertReward = connection.prepareStatement(INSERT_REWARD);
             PreparedStatement insertItemEscrow = connection.prepareStatement("""
                     INSERT INTO escrow_items (batch_id, line_no, outstanding_units)
                     VALUES (?, ?, ?)
                     """)) {
            int lineNo = 0;
            for (RewardItem reward : batch.rewardBundle().items()) {
                insertReward.setString(1, dbUuid(batch.batchId()));
                insertReward.setInt(2, lineNo);
                if (reward instanceof ItemReward item) {
                    insertReward.setString(3, "ITEM");
                    insertReward.setBytes(4, item.itemBlob());
                    insertReward.setInt(5, item.itemFormatVersion());
                    setNullableText(insertReward, 6, item.providerName());
                    setNullableText(insertReward, 7, item.providerItemId());
                    setNullableText(insertReward, 8, item.material());
                    insertReward.setNull(9, Types.BIGINT);
                    insertReward.executeUpdate();

                    insertItemEscrow.setString(1, dbUuid(batch.batchId()));
                    insertItemEscrow.setInt(2, lineNo);
                    insertItemEscrow.setInt(3, batch.totalQuantity());
                    insertItemEscrow.executeUpdate();
                } else if (reward instanceof CurrencyReward currency) {
                    insertReward.setString(3, "CURRENCY");
                    insertReward.setNull(4, Types.BLOB);
                    insertReward.setNull(5, Types.INTEGER);
                    insertReward.setNull(6, Types.VARCHAR);
                    insertReward.setNull(7, Types.VARCHAR);
                    insertReward.setNull(8, Types.VARCHAR);
                    insertReward.setLong(9, currency.amount().minorUnits());
                    insertReward.executeUpdate();
                } else {
                    throw new SQLException("Unsupported reward item type: " + reward.getClass().getName());
                }
                lineNo++;
            }
        }

        Optional<Money> currencyTotal = batch.rewardBundle().currencyTotal();
        if (currencyTotal.isPresent()) {
            try (PreparedStatement insertCurrencyEscrow = connection.prepareStatement("""
                    INSERT INTO escrow_currency (batch_id, outstanding_minor)
                    VALUES (?, ?)
                    """)) {
                insertCurrencyEscrow.setString(1, dbUuid(batch.batchId()));
                insertCurrencyEscrow.setLong(2,
                        currencyTotal.get().multiply(batch.totalQuantity()).minorUnits());
                insertCurrencyEscrow.executeUpdate();
            }
        }
    }

    private Optional<VoucherBatch> findOne(Connection connection, String column, UUID value)
            throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT " + BATCH_COLUMNS + " FROM voucher_batches WHERE " + column + " = ?")) {
            query.setString(1, dbUuid(value));
            try (ResultSet resultSet = query.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(hydrate(connection, readRow(resultSet)));
            }
        }
    }

    private VoucherBatch hydrate(Connection connection, BatchRow row) throws SQLException {
        RewardBundle rewards = loadRewardBundle(connection, row.batchId(), row.currencyScale());
        return new VoucherBatch(
                row.batchId(),
                row.issuanceTxnId(),
                row.issuerUuid(),
                row.mode(),
                row.boundUuid(),
                rewards,
                row.totalQuantity(),
                row.redeemedQuantity(),
                row.remainingQuantity(),
                row.status(),
                row.currencyScale(),
                readInstant(row.createdAt()),
                row.expiresAt() == null ? null : readInstant(row.expiresAt())
        );
    }

    private RewardBundle loadRewardBundle(Connection connection, UUID batchId, int currencyScale)
            throws SQLException {
        List<RewardItem> items = new ArrayList<>();
        int expectedLine = 0;
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT line_no, kind, item_blob, item_format_version,
                       item_provider_name, item_provider_item_id, item_material, amount_minor
                FROM voucher_rewards
                WHERE batch_id = ?
                ORDER BY line_no ASC
                """)) {
            query.setString(1, dbUuid(batchId));
            try (ResultSet resultSet = query.executeQuery()) {
                while (resultSet.next()) {
                    int lineNo = resultSet.getInt("line_no");
                    if (lineNo != expectedLine) {
                        throw new SQLException(
                                "Reward lines for batch " + batchId + " are not contiguous at " + expectedLine);
                    }
                    String kind = resultSet.getString("kind");
                    if ("ITEM".equals(kind)) {
                        byte[] blob = resultSet.getBytes("item_blob");
                        Integer formatVersion = readNullableInt(resultSet, "item_format_version");
                        if (blob == null || formatVersion == null) {
                            throw new SQLException("Incomplete ITEM reward at line " + lineNo);
                        }
                        items.add(new ItemReward(
                                blob,
                                formatVersion,
                                resultSet.getString("item_provider_name"),
                                resultSet.getString("item_provider_item_id"),
                                resultSet.getString("item_material")
                        ));
                    } else if ("CURRENCY".equals(kind)) {
                        Long amountMinor = readNullableLong(resultSet, "amount_minor");
                        if (amountMinor == null) {
                            throw new SQLException("Incomplete CURRENCY reward at line " + lineNo);
                        }
                        items.add(new CurrencyReward(new Money(amountMinor, currencyScale)));
                    } else {
                        throw new SQLException("Unknown reward kind '" + kind + "' at line " + lineNo);
                    }
                    expectedLine++;
                }
            }
        }
        if (items.isEmpty()) {
            throw new SQLException("Batch " + batchId + " has no reward rows");
        }
        return new RewardBundle(items);
    }

    private static BatchRow readRow(ResultSet resultSet) throws SQLException {
        return new BatchRow(
                readUuid(resultSet.getString("batch_id")),
                readUuid(resultSet.getString("issuance_txn_id")),
                readUuid(resultSet.getString("issuer_uuid")),
                VoucherMode.valueOf(resultSet.getString("mode")),
                readUuid(resultSet.getString("bound_uuid")),
                resultSet.getInt("total_quantity"),
                resultSet.getInt("redeemed_quantity"),
                resultSet.getInt("remaining_quantity"),
                BatchStatus.valueOf(resultSet.getString("status")),
                resultSet.getInt("currency_scale"),
                resultSet.getLong("created_at"),
                readNullableLong(resultSet, "expires_at")
        );
    }

    private record BatchRow(
            UUID batchId,
            UUID issuanceTxnId,
            UUID issuerUuid,
            VoucherMode mode,
            UUID boundUuid,
            int totalQuantity,
            int redeemedQuantity,
            int remainingQuantity,
            BatchStatus status,
            int currencyScale,
            long createdAt,
            Long expiresAt
    ) {
    }
}
