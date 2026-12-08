package com.splitledger.ledger;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, Long> {
    List<LedgerTransaction> findByGroupIdOrderByCreatedAtDescIdDesc(Long groupId);
    boolean existsByReversedTxId(Long reversedTxId);
}
