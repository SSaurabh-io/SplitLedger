package com.splitledger.ledger;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "groups")
public class LedgerGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 10)
    private String currency = "INR";

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Version
    @Column(nullable = false)
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    protected LedgerGroup() {}

    public LedgerGroup(String name, String currency, Long createdBy) {
        this.name = name;
        this.currency = (currency == null || currency.isBlank()) ? "INR" : currency.toUpperCase();
        this.createdBy = createdBy;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getCurrency() { return currency; }
    public Long getCreatedBy() { return createdBy; }
    public Long getVersion() { return version; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void touchVersion() { this.version = (this.version == null ? 0L : this.version); }
}
