package com.splitledger.ledger;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {
    List<LedgerEntry> findByGroupIdOrderByCreatedAtDescIdDesc(Long groupId);
    List<LedgerEntry> findByTransactionIdOrderByIdAsc(Long transactionId);
}
