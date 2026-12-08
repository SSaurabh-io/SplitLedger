ALTER TABLE users ADD COLUMN upi_id VARCHAR(120);

ALTER TABLE group_members
    ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'MEMBER'
    CHECK (role IN ('ADMIN', 'MEMBER'));

ALTER TABLE ledger_transactions
    ADD COLUMN category VARCHAR(40) NOT NULL DEFAULT 'GENERAL',
    ADD COLUMN reversed_tx_id BIGINT REFERENCES ledger_transactions(id);

ALTER TABLE ledger_transactions DROP CONSTRAINT ledger_transactions_type_check;
ALTER TABLE ledger_transactions
    ADD CONSTRAINT ledger_transactions_type_check
    CHECK (type IN ('EXPENSE', 'SETTLEMENT', 'REVERSAL'));

CREATE UNIQUE INDEX uq_reversed_tx ON ledger_transactions(reversed_tx_id)
    WHERE reversed_tx_id IS NOT NULL;
