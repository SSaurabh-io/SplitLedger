package com.splitledger.ledger;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_id", nullable = false)
    private Long transactionId;

    @Column(name = "group_id", nullable = false)
    private Long groupId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    protected LedgerEntry() {}

    public LedgerEntry(Long transactionId, Long groupId, Long userId, long amountPaise) {
        this.transactionId = transactionId;
        this.groupId = groupId;
        this.userId = userId;
        this.amountPaise = amountPaise;
    }

    public Long getId() { return id; }
    public Long getTransactionId() { return transactionId; }
    public Long getGroupId() { return groupId; }
    public Long getUserId() { return userId; }
    public long getAmountPaise() { return amountPaise; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
