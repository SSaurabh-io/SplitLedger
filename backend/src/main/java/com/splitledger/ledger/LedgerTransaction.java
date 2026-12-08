package com.splitledger.ledger;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "ledger_transactions")
public class LedgerTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "group_id", nullable = false)
    private Long groupId;

    @Column(nullable = false, length = 20)
    private String type;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(name = "total_paise", nullable = false)
    private long totalPaise;

    @Column(name = "split_type", nullable = false, length = 20)
    private String splitType;

    @Column(nullable = false, length = 40)
    private String category = "GENERAL";

    @Column(name = "reversed_tx_id")
    private Long reversedTxId;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    protected LedgerTransaction() {}

    public LedgerTransaction(
            Long groupId, String type, String description, long totalPaise,
            String splitType, String category, Long reversedTxId, Long createdBy) {
        this.groupId = groupId;
        this.type = type;
        this.description = description;
        this.totalPaise = totalPaise;
        this.splitType = splitType;
        this.category = (category == null || category.isBlank()) ? "GENERAL" : category.toUpperCase();
        this.reversedTxId = reversedTxId;
        this.createdBy = createdBy;
    }

    public Long getId() { return id; }
    public Long getGroupId() { return groupId; }
    public String getType() { return type; }
    public String getDescription() { return description; }
    public long getTotalPaise() { return totalPaise; }
    public String getSplitType() { return splitType; }
    public String getCategory() { return category; }
    public Long getReversedTxId() { return reversedTxId; }
    public Long getCreatedBy() { return createdBy; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
