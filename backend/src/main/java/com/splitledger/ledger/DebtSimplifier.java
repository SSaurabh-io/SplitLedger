package com.splitledger.ledger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public final class DebtSimplifier {

    private DebtSimplifier() {}

    public record Transfer(Long fromUserId, Long toUserId, long amountPaise) {}

    public record SimplificationPlan(
            List<Transfer> transfers,
            int naiveTransferCount,
            int simplifiedTransferCount
    ) {}

    private record BalanceNode(Long userId, long amountPaise) {}

    public static SimplificationPlan simplify(Map<Long, Long> netBalancesPaise) {
        PriorityQueue<BalanceNode> creditors = new PriorityQueue<>(
                Comparator.comparingLong(BalanceNode::amountPaise).reversed()
                        .thenComparingLong(BalanceNode::userId));
        PriorityQueue<BalanceNode> debtors = new PriorityQueue<>(
                Comparator.comparingLong(BalanceNode::amountPaise).reversed()
                        .thenComparingLong(BalanceNode::userId));

        for (Map.Entry<Long, Long> entry : netBalancesPaise.entrySet()) {
            long bal = entry.getValue() == null ? 0L : entry.getValue();
            if (bal > 0) {
                creditors.add(new BalanceNode(entry.getKey(), bal));
            } else if (bal < 0) {
                debtors.add(new BalanceNode(entry.getKey(), -bal));
            }
        }

        int naivePairs = creditors.size() * debtors.size();
        List<Transfer> transfers = new ArrayList<>();

        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            BalanceNode creditor = creditors.poll();
            BalanceNode debtor = debtors.poll();

            long settled = Math.min(creditor.amountPaise(), debtor.amountPaise());
            transfers.add(new Transfer(debtor.userId(), creditor.userId(), settled));

            long credLeft = creditor.amountPaise() - settled;
            long debtLeft = debtor.amountPaise() - settled;

            if (credLeft > 0) {
                creditors.add(new BalanceNode(creditor.userId(), credLeft));
            }
            if (debtLeft > 0) {
                debtors.add(new BalanceNode(debtor.userId(), debtLeft));
            }
        }

        return new SimplificationPlan(transfers, Math.max(naivePairs, transfers.size()), transfers.size());
    }
}
