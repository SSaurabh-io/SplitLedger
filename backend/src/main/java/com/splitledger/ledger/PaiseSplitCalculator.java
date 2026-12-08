package com.splitledger.ledger;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class PaiseSplitCalculator {

    private PaiseSplitCalculator() {}

    public static Map<Long, Long> splitEqual(long totalPaise, List<Long> participantIds) {
        if (totalPaise <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Total amount must be positive.");
        }
        if (participantIds == null || participantIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one participant is required.");
        }
        List<Long> sorted = new ArrayList<>(participantIds.stream().distinct().toList());
        sorted.sort(Comparator.naturalOrder());

        long baseShare = totalPaise / sorted.size();
        long remainder = totalPaise % sorted.size();

        Map<Long, Long> shares = new LinkedHashMap<>();
        for (int i = 0; i < sorted.size(); i++) {
            long share = baseShare + (i < remainder ? 1L : 0L);
            if (share > 0) {
                shares.put(sorted.get(i), share);
            }
        }
        return shares;
    }

    public static Map<Long, Long> splitExact(long totalPaise, Map<Long, Long> exactPaiseByUser) {
        if (totalPaise <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Total amount must be positive.");
        }
        if (exactPaiseByUser == null || exactPaiseByUser.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Exact shares are required.");
        }
        long sum = 0L;
        Map<Long, Long> shares = new LinkedHashMap<>();
        for (Map.Entry<Long, Long> e : exactPaiseByUser.entrySet()) {
            long val = e.getValue() == null ? 0L : e.getValue();
            if (val <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each exact share must be positive.");
            }
            sum += val;
            shares.put(e.getKey(), val);
        }
        if (sum != totalPaise) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Exact shares (" + sum + " paise) must equal total (" + totalPaise + " paise)."
            );
        }
        return shares;
    }

    public static Map<Long, Long> splitPercentage(long totalPaise, Map<Long, BigDecimal> pctByUser) {
        if (totalPaise <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Total amount must be positive.");
        }
        if (pctByUser == null || pctByUser.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percentage shares are required.");
        }
        BigDecimal totalPct = BigDecimal.ZERO;
        List<Long> sortedUsers = new ArrayList<>(pctByUser.keySet());
        sortedUsers.sort(Comparator.naturalOrder());

        for (Long uid : sortedUsers) {
            BigDecimal pct = pctByUser.get(uid);
            if (pct == null || pct.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each percentage must be > 0.");
            }
            totalPct = totalPct.add(pct);
        }
        if (totalPct.subtract(new BigDecimal("100")).abs().compareTo(new BigDecimal("0.01")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percentages must sum to 100%.");
        }

        BigDecimal hundred = new BigDecimal("100");
        Map<Long, Long> shares = new LinkedHashMap<>();
        long allocated = 0L;
        for (Long uid : sortedUsers) {
            long share = BigDecimal.valueOf(totalPaise)
                    .multiply(pctByUser.get(uid))
                    .divide(hundred, 0, RoundingMode.FLOOR)
                    .longValue();
            shares.put(uid, share);
            allocated += share;
        }

        long remainder = totalPaise - allocated;
        for (int i = 0; i < remainder; i++) {
            Long uid = sortedUsers.get(i % sortedUsers.size());
            shares.put(uid, shares.get(uid) + 1L);
        }
        shares.entrySet().removeIf(e -> e.getValue() <= 0);
        return shares;
    }
}
