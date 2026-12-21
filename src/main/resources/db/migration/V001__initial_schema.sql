-- myVoucher initial logical schema (T005).
-- The schema_version table itself is bootstrapped by MigrationManager.

CREATE TABLE voucher_batches (
    batch_id TEXT PRIMARY KEY NOT NULL,
    issuance_txn_id TEXT NOT NULL UNIQUE,
    issuer_uuid TEXT NOT NULL,
    mode TEXT NOT NULL CHECK (mode IN ('FREE', 'BOUND')),
    bound_uuid TEXT,
    total_quantity INTEGER NOT NULL CHECK (total_quantity > 0),
    redeemed_quantity INTEGER NOT NULL DEFAULT 0 CHECK (redeemed_quantity >= 0),
    remaining_quantity INTEGER NOT NULL CHECK (remaining_quantity >= 0),
    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'EXPIRED')),
    currency_scale INTEGER NOT NULL CHECK (currency_scale >= 0),
    created_at INTEGER NOT NULL,
    expires_at INTEGER,
    CHECK (remaining_quantity + redeemed_quantity = total_quantity),
    CHECK (redeemed_quantity <= total_quantity),
    CHECK ((mode = 'BOUND' AND bound_uuid IS NOT NULL)
        OR (mode = 'FREE' AND bound_uuid IS NULL)),
    CHECK (expires_at IS NULL OR expires_at > created_at)
);

CREATE INDEX idx_voucher_batches_issuer ON voucher_batches (issuer_uuid);
CREATE INDEX idx_voucher_batches_expiry ON voucher_batches (status, expires_at);

CREATE TABLE voucher_rewards (
    batch_id TEXT NOT NULL REFERENCES voucher_batches (batch_id),
    line_no INTEGER NOT NULL CHECK (line_no >= 0),
    kind TEXT NOT NULL CHECK (kind IN ('ITEM', 'CURRENCY')),
    item_blob BLOB,
    item_format_version INTEGER,
    item_provider_name TEXT,
    item_provider_item_id TEXT,
    item_material TEXT,
    amount_minor INTEGER,
    PRIMARY KEY (batch_id, line_no),
    CHECK (
        (kind = 'ITEM'
            AND item_blob IS NOT NULL
            AND item_format_version IS NOT NULL
            AND item_format_version > 0
            AND amount_minor IS NULL)
        OR
        (kind = 'CURRENCY'
            AND item_blob IS NULL
            AND item_format_version IS NULL
            AND item_provider_name IS NULL
            AND item_provider_item_id IS NULL
            AND item_material IS NULL
            AND amount_minor IS NOT NULL
            AND amount_minor > 0)
    )
);

CREATE TABLE voucher_transactions (
    txn_id TEXT PRIMARY KEY NOT NULL,
    type TEXT NOT NULL CHECK (type IN ('ISSUE', 'REDEEM', 'EXPIRE', 'CLAIM')),
    state TEXT NOT NULL CHECK (state IN (
        'CREATED', 'IN_PROGRESS', 'COMPLETED', 'FAILED', 'RECOVERY_REQUIRED'
    )),
    batch_id TEXT NOT NULL,
    actor_uuid TEXT,
    manual_retry_used INTEGER NOT NULL DEFAULT 0 CHECK (manual_retry_used IN (0, 1)),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    error_code TEXT,
    CHECK (updated_at >= created_at)
);

CREATE INDEX idx_voucher_transactions_state ON voucher_transactions (state);
CREATE INDEX idx_voucher_transactions_batch ON voucher_transactions (batch_id, created_at);

CREATE TABLE voucher_transaction_steps (
    txn_id TEXT NOT NULL REFERENCES voucher_transactions (txn_id),
    step_no INTEGER NOT NULL CHECK (step_no >= 0),
    step_name TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('PENDING', 'STARTED', 'DONE', 'FAILED', 'SKIPPED')),
    evidence BLOB,
    updated_at INTEGER NOT NULL,
    PRIMARY KEY (txn_id, step_no),
    UNIQUE (txn_id, step_name)
);

CREATE TABLE redemption_claims (
    redemption_id TEXT PRIMARY KEY NOT NULL REFERENCES voucher_transactions (txn_id),
    batch_id TEXT NOT NULL REFERENCES voucher_batches (batch_id),
    redeemer_uuid TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('OPEN', 'DELIVERED', 'CLOSED')),
    created_at INTEGER NOT NULL,
    delivered_at INTEGER,
    CHECK ((status = 'DELIVERED' AND delivered_at IS NOT NULL)
        OR (status <> 'DELIVERED' AND delivered_at IS NULL))
);

CREATE INDEX idx_redemption_claims_batch_status ON redemption_claims (batch_id, status);

CREATE TABLE expiry_refund_claims (
    batch_id TEXT PRIMARY KEY NOT NULL REFERENCES voucher_batches (batch_id),
    issuer_uuid TEXT NOT NULL,
    remaining_quantity_snapshot INTEGER NOT NULL CHECK (remaining_quantity_snapshot > 0),
    status TEXT NOT NULL CHECK (status IN ('OPEN', 'DELIVERED')),
    created_at INTEGER NOT NULL,
    closed_at INTEGER,
    CHECK ((status = 'DELIVERED' AND closed_at IS NOT NULL)
        OR (status = 'OPEN' AND closed_at IS NULL))
);

CREATE TABLE escrow_items (
    batch_id TEXT NOT NULL,
    line_no INTEGER NOT NULL,
    outstanding_units INTEGER NOT NULL CHECK (outstanding_units >= 0),
    PRIMARY KEY (batch_id, line_no),
    FOREIGN KEY (batch_id, line_no) REFERENCES voucher_rewards (batch_id, line_no)
);

CREATE TABLE escrow_currency (
    batch_id TEXT PRIMARY KEY NOT NULL REFERENCES voucher_batches (batch_id),
    outstanding_minor INTEGER NOT NULL CHECK (outstanding_minor >= 0)
);

CREATE TABLE treasury_transactions (
    treasury_txn_id TEXT PRIMARY KEY NOT NULL,
    issuance_txn_id TEXT NOT NULL UNIQUE REFERENCES voucher_transactions (txn_id),
    issuer_uuid TEXT NOT NULL,
    amount_minor INTEGER NOT NULL CHECK (amount_minor > 0),
    currency_scale INTEGER NOT NULL CHECK (currency_scale >= 0),
    treasury_kind TEXT NOT NULL CHECK (treasury_kind IN ('BANK', 'PLAYER')),
    treasury_reference TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('PENDING', 'CONFIRMED', 'FAILED', 'REVERSED')),
    vault_evidence TEXT,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    CHECK (updated_at >= created_at)
);

CREATE TABLE voucher_transfer_logs (
    log_id INTEGER PRIMARY KEY AUTOINCREMENT,
    occurred_at INTEGER NOT NULL,
    batch_id TEXT NOT NULL REFERENCES voucher_batches (batch_id),
    sender_uuid TEXT NOT NULL,
    receiver_uuid TEXT NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0)
);

CREATE INDEX idx_voucher_transfer_logs_batch ON voucher_transfer_logs (batch_id, occurred_at);
CREATE INDEX idx_voucher_transfer_logs_sender ON voucher_transfer_logs (sender_uuid, occurred_at);
CREATE INDEX idx_voucher_transfer_logs_receiver ON voucher_transfer_logs (receiver_uuid, occurred_at);

CREATE TABLE audit_events (
    event_id INTEGER PRIMARY KEY AUTOINCREMENT,
    occurred_at INTEGER NOT NULL,
    actor_uuid TEXT,
    action TEXT NOT NULL,
    target_txn_id TEXT,
    target_batch_id TEXT,
    reason TEXT,
    result_summary TEXT
);

CREATE INDEX idx_audit_events_time ON audit_events (occurred_at);
CREATE INDEX idx_audit_events_txn ON audit_events (target_txn_id);
CREATE INDEX idx_audit_events_batch ON audit_events (target_batch_id);

CREATE TABLE plugin_settings (
    setting_key TEXT PRIMARY KEY NOT NULL,
    setting_value TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);
