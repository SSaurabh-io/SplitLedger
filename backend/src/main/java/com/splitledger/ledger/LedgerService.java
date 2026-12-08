package com.splitledger.ledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.splitledger.identity.User;
import com.splitledger.identity.UserRepository;
import com.splitledger.ledger.LedgerDtos.*;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LedgerService {

    private final LedgerGroupRepository groupRepo;
    private final GroupMemberRepository memberRepo;
    private final LedgerTransactionRepository txRepo;
    private final LedgerEntryRepository entryRepo;
    private final UserRepository userRepo;
    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    public LedgerService(
            LedgerGroupRepository groupRepo,
            GroupMemberRepository memberRepo,
            LedgerTransactionRepository txRepo,
            LedgerEntryRepository entryRepo,
            UserRepository userRepo,
            IdempotencyService idempotencyService,
            ObjectMapper objectMapper) {
        this.groupRepo = groupRepo;
        this.memberRepo = memberRepo;
        this.txRepo = txRepo;
        this.entryRepo = entryRepo;
        this.userRepo = userRepo;
        this.idempotencyService = idempotencyService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public GroupSummary createGroup(CreateGroupRequest req, User actor) {
        LedgerGroup group = groupRepo.save(new LedgerGroup(req.name().trim(), req.currency(), actor.getId()));
        memberRepo.save(new GroupMember(group.getId(), actor.getId(), "ADMIN"));
        return new GroupSummary(
                group.getId(), group.getName(), group.getCurrency(),
                "ADMIN", 1, 0L, group.getVersion(), group.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<GroupSummary> listMyGroups(User actor) {
        List<GroupMember> memberships = memberRepo.findByUserId(actor.getId());
        List<GroupSummary> result = new ArrayList<>();
        for (GroupMember m : memberships) {
            Optional<LedgerGroup> opt = groupRepo.findById(m.getGroupId());
            if (opt.isEmpty()) continue;
            LedgerGroup g = opt.get();
            List<GroupMember> allMembers = memberRepo.findByGroupIdOrderByJoinedAtAsc(g.getId());
            long myNet = entryRepo.findByGroupIdOrderByCreatedAtDescIdDesc(g.getId()).stream()
                    .filter(e -> e.getUserId().equals(actor.getId()))
                    .mapToLong(LedgerEntry::getAmountPaise)
                    .sum();
            result.add(new GroupSummary(
                    g.getId(), g.getName(), g.getCurrency(),
                    m.getRole(), allMembers.size(), myNet, g.getVersion(), g.getCreatedAt()
            ));
        }
        result.sort(Comparator.comparing(GroupSummary::createdAt).reversed());
        return result;
    }

    @Transactional
    public MemberBalance addMemberByEmail(Long groupId, String email, User actor) {
        requireAdmin(groupId, actor.getId());
        User target = userRepo.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No registered SplitLedger user found with email: " + email.trim()));
        if (memberRepo.existsByGroupIdAndUserId(groupId, target.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User is already a member of this group.");
        }
        memberRepo.save(new GroupMember(groupId, target.getId(), "MEMBER"));
        return new MemberBalance(target.getId(), target.getName(), target.getEmail(), "MEMBER", target.getUpiId(), 0L);
    }

    @Transactional
    public void removeMember(Long groupId, Long targetUserId, User actor) {
        requireAdmin(groupId, actor.getId());
        if (targetUserId.equals(actor.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Admin cannot remove themselves.");
        }
        GroupMember target = memberRepo.findByGroupIdAndUserId(groupId, targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Member not found in group."));
        long balance = entryRepo.findByGroupIdOrderByCreatedAtDescIdDesc(groupId).stream()
                .filter(e -> e.getUserId().equals(targetUserId))
                .mapToLong(LedgerEntry::getAmountPaise)
                .sum();
        if (balance != 0L) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot remove member with non-zero balance (" + formatInr(balance) + "). Settle first.");
        }
        memberRepo.delete(target);
    }

    @Transactional
    public TransactionResult recordExpense(
            Long groupId, CreateExpenseRequest req, String idempotencyKey, User actor) {
        requireMember(groupId, actor.getId());
        String requestHash = idempotencyService.sha256("EXPENSE:" + groupId + ":" + toJson(req));

        Optional<IdempotencyRecord> existing = idempotencyService.checkExisting(actor.getId(), idempotencyKey, requestHash);
        if (existing.isPresent()) {
            return new TransactionResult(fromJson(existing.get().getResponseBody(), TransactionDto.class), true);
        }

        LedgerGroup group = requireGroup(groupId);
        List<GroupMember> members = memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId);
        Set<Long> memberIds = members.stream().map(GroupMember::getUserId).collect(Collectors.toSet());

        if (!memberIds.contains(req.paidByUserId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payer must be a member of this group.");
        }

        String splitType = req.splitType().trim().toUpperCase(Locale.ROOT);
        Map<Long, Long> debitShares;
        switch (splitType) {
            case "EQUAL" -> {
                List<Long> participantIds = (req.splits() == null || req.splits().isEmpty())
                        ? new ArrayList<>(memberIds)
                        : req.splits().stream().map(SplitShareInput::userId).toList();
                validateParticipants(participantIds, memberIds);
                debitShares = PaiseSplitCalculator.splitEqual(req.totalPaise(), participantIds);
            }
            case "EXACT" -> {
                Map<Long, Long> exactMap = new LinkedHashMap<>();
                if (req.splits() != null) {
                    for (SplitShareInput s : req.splits()) {
                        exactMap.put(s.userId(), s.exactPaise());
                    }
                }
                validateParticipants(new ArrayList<>(exactMap.keySet()), memberIds);
                debitShares = PaiseSplitCalculator.splitExact(req.totalPaise(), exactMap);
            }
            case "PERCENTAGE" -> {
                Map<Long, BigDecimal> pctMap = new LinkedHashMap<>();
                if (req.splits() != null) {
                    for (SplitShareInput s : req.splits()) {
                        pctMap.put(s.userId(), s.percentage());
                    }
                }
                validateParticipants(new ArrayList<>(pctMap.keySet()), memberIds);
                debitShares = PaiseSplitCalculator.splitPercentage(req.totalPaise(), pctMap);
            }
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Unsupported splitType. Use EQUAL, EXACT, or PERCENTAGE.");
        }

        LedgerTransaction tx = txRepo.save(new LedgerTransaction(
                groupId, "EXPENSE", req.description().trim(),
                req.totalPaise(), splitType, req.category(), null, actor.getId()));

        List<LedgerEntry> entries = new ArrayList<>();
        entries.add(new LedgerEntry(tx.getId(), groupId, req.paidByUserId(), req.totalPaise()));
        for (Map.Entry<Long, Long> share : debitShares.entrySet()) {
            entries.add(new LedgerEntry(tx.getId(), groupId, share.getKey(), -share.getValue()));
        }

        assertZeroSum(entries);
        List<LedgerEntry> savedEntries = entryRepo.saveAll(entries);
        bumpGroupVersion(group);

        TransactionDto dto = toTransactionDto(tx, savedEntries, loadUserMap(memberIds));
        saveIdempotencySafely(actor.getId(), idempotencyKey, requestHash, 201, dto);
        return new TransactionResult(dto, false);
    }

    @Transactional
    public TransactionResult recordSettlement(
            Long groupId, CreateSettlementRequest req, String idempotencyKey, User actor) {
        requireMember(groupId, actor.getId());
        if (req.fromUserId().equals(req.toUserId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot settle with yourself.");
        }

        String requestHash = idempotencyService.sha256("SETTLE:" + groupId + ":" + toJson(req));
        Optional<IdempotencyRecord> existing = idempotencyService.checkExisting(actor.getId(), idempotencyKey, requestHash);
        if (existing.isPresent()) {
            return new TransactionResult(fromJson(existing.get().getResponseBody(), TransactionDto.class), true);
        }

        LedgerGroup group = requireGroup(groupId);
        List<GroupMember> members = memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId);
        Set<Long> memberIds = members.stream().map(GroupMember::getUserId).collect(Collectors.toSet());
        if (!memberIds.contains(req.fromUserId()) || !memberIds.contains(req.toUserId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Both users must belong to this group.");
        }

        Map<Long, User> userMap = loadUserMap(memberIds);
        String fromName = userMap.get(req.fromUserId()).getName();
        String toName = userMap.get(req.toUserId()).getName();
        String desc = (req.note() != null && !req.note().isBlank())
                ? req.note().trim()
                : fromName + " settled with " + toName;

        LedgerTransaction tx = txRepo.save(new LedgerTransaction(
                groupId, "SETTLEMENT", desc, req.amountPaise(), "DIRECT", "SETTLEMENT", null, actor.getId()));

        List<LedgerEntry> entries = List.of(
                new LedgerEntry(tx.getId(), groupId, req.fromUserId(), req.amountPaise()),
                new LedgerEntry(tx.getId(), groupId, req.toUserId(), -req.amountPaise())
        );
        assertZeroSum(entries);
        List<LedgerEntry> savedEntries = entryRepo.saveAll(entries);
        bumpGroupVersion(group);

        TransactionDto dto = toTransactionDto(tx, savedEntries, userMap);
        saveIdempotencySafely(actor.getId(), idempotencyKey, requestHash, 201, dto);
        return new TransactionResult(dto, false);
    }

    @Transactional
    public TransactionDto reverseTransaction(Long groupId, Long txId, User actor) {
        GroupMember membership = requireMember(groupId, actor.getId());
        LedgerGroup group = requireGroup(groupId);
        LedgerTransaction original = txRepo.findById(txId)
                .filter(t -> t.getGroupId().equals(groupId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaction not found."));

        if ("REVERSAL".equals(original.getType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot reverse a reversal entry.");
        }
        if (!"ADMIN".equals(membership.getRole()) && !original.getCreatedBy().equals(actor.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a group ADMIN or creator can reverse a transaction.");
        }
        if (txRepo.existsByReversedTxId(original.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This transaction has already been reversed.");
        }

        List<LedgerEntry> origEntries = entryRepo.findByTransactionIdOrderByIdAsc(original.getId());
        LedgerTransaction reversal = txRepo.save(new LedgerTransaction(
                groupId, "REVERSAL", "Reversal of #" + original.getId() + ": " + original.getDescription(),
                original.getTotalPaise(), original.getSplitType(), original.getCategory(),
                original.getId(), actor.getId()));

        List<LedgerEntry> negated = origEntries.stream()
                .map(e -> new LedgerEntry(reversal.getId(), groupId, e.getUserId(), -e.getAmountPaise()))
                .toList();
        assertZeroSum(negated);
        List<LedgerEntry> saved = entryRepo.saveAll(negated);
        bumpGroupVersion(group);

        Set<Long> memberIds = memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId).stream()
                .map(GroupMember::getUserId).collect(Collectors.toSet());
        return toTransactionDto(reversal, saved, loadUserMap(memberIds));
    }

    @Transactional(readOnly = true)
    public GroupDashboardResponse getGroupDashboard(Long groupId, User actor) {
        GroupMember myMembership = requireMember(groupId, actor.getId());
        LedgerGroup group = requireGroup(groupId);
        List<GroupMember> members = memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId);
        Set<Long> memberIds = members.stream().map(GroupMember::getUserId).collect(Collectors.toSet());
        Map<Long, User> userMap = loadUserMap(memberIds);

        List<LedgerTransaction> transactions = txRepo.findByGroupIdOrderByCreatedAtDescIdDesc(groupId);
        List<LedgerEntry> allEntries = entryRepo.findByGroupIdOrderByCreatedAtDescIdDesc(groupId);

        Map<Long, Long> netByUser = new LinkedHashMap<>();
        for (GroupMember m : members) {
            netByUser.put(m.getUserId(), 0L);
        }

        long totalCredits = 0L;
        long totalDebits = 0L;
        Map<Long, List<LedgerEntry>> entriesByTx = new HashMap<>();
        for (LedgerEntry e : allEntries) {
            netByUser.merge(e.getUserId(), e.getAmountPaise(), Long::sum);
            if (e.getAmountPaise() > 0) totalCredits += e.getAmountPaise();
            else totalDebits += Math.abs(e.getAmountPaise());
            entriesByTx.computeIfAbsent(e.getTransactionId(), k -> new ArrayList<>()).add(e);
        }

        List<MemberBalance> memberBalances = members.stream().map(m -> {
            User u = userMap.get(m.getUserId());
            return new MemberBalance(
                    u.getId(), u.getName(), u.getEmail(),
                    m.getRole(), u.getUpiId(), netByUser.getOrDefault(u.getId(), 0L));
        }).toList();

        DebtSimplifier.SimplificationPlan plan = DebtSimplifier.simplify(netByUser);
        List<SimplifiedTransferDto> transferDtos = plan.transfers().stream().map(t -> {
            User from = userMap.get(t.fromUserId());
            User to = userMap.get(t.toUserId());
            String upiLink = buildUpiLink(to.getUpiId(), to.getName(), t.amountPaise(), group.getName());
            return new SimplifiedTransferDto(
                    from.getId(), from.getName(),
                    to.getId(), to.getName(), to.getUpiId(),
                    t.amountPaise(), upiLink);
        }).toList();

        Set<Long> reversedIds = transactions.stream()
                .map(LedgerTransaction::getReversedTxId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());

        long totalSpend = 0L;
        Map<String, Long> spendByCategory = new LinkedHashMap<>();
        List<TransactionDto> txDtos = new ArrayList<>();
        for (LedgerTransaction tx : transactions) {
            boolean isReversed = reversedIds.contains(tx.getId());
            if ("EXPENSE".equals(tx.getType()) && !isReversed) {
                totalSpend += tx.getTotalPaise();
                spendByCategory.merge(tx.getCategory(), tx.getTotalPaise(), Long::sum);
            }
            List<LedgerEntry> txEntries = entriesByTx.getOrDefault(tx.getId(), List.of());
            txDtos.add(toTransactionDto(tx, txEntries, userMap, isReversed));
        }

        List<CategorySpendDto> categories = spendByCategory.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(e -> new CategorySpendDto(e.getKey(), e.getValue()))
                .toList();

        long netSum = totalCredits - totalDebits;
        AuditProofDto audit = new AuditProofDto(
                netSum == 0L, totalCredits, totalDebits, netSum, allEntries.size(), group.getVersion());

        return new GroupDashboardResponse(
                group.getId(), group.getName(), group.getCurrency(), myMembership.getRole(),
                group.getVersion(), totalSpend, plan.naiveTransferCount(), plan.simplifiedTransferCount(),
                memberBalances, transferDtos, categories, txDtos, audit);
    }

    @Transactional(readOnly = true)
    public String exportCsv(Long groupId, User actor) {
        GroupDashboardResponse dash = getGroupDashboard(groupId, actor);
        StringBuilder sb = new StringBuilder();
        sb.append("TxId,Timestamp,Type,Category,Description,SplitType,Member,EntryType,AmountINR,AmountPaise\n");
        for (TransactionDto tx : dash.transactions()) {
            for (LedgerEntryDto e : tx.entries()) {
                String entryType = e.amountPaise() >= 0 ? "CREDIT" : "DEBIT";
                sb.append(tx.id()).append(',')
                        .append(tx.createdAt()).append(',')
                        .append(tx.type()).append(',')
                        .append(csvSafe(tx.category())).append(',')
                        .append(csvSafe(tx.description())).append(',')
                        .append(tx.splitType()).append(',')
                        .append(csvSafe(e.userName())).append(',')
                        .append(entryType).append(',')
                        .append(String.format(Locale.US, "%.2f", e.amountPaise() / 100.0)).append(',')
                        .append(e.amountPaise()).append('\n');
            }
        }
        return sb.toString();
    }

    private void bumpGroupVersion(LedgerGroup group) {
        group.touchVersion();
        groupRepo.saveAndFlush(group);
    }

    private void assertZeroSum(List<LedgerEntry> entries) {
        long sum = entries.stream().mapToLong(LedgerEntry::getAmountPaise).sum();
        if (sum != 0L) {
            throw new IllegalStateException("Double-entry invariant violated: entries sum to " + sum + " paise.");
        }
    }

    private void validateParticipants(List<Long> participantIds, Set<Long> memberIds) {
        if (participantIds == null || participantIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one participant is required.");
        }
        for (Long id : participantIds) {
            if (!memberIds.contains(id)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "User #" + id + " is not a member of this group.");
            }
        }
    }

    private void saveIdempotencySafely(Long userId, String key, String hash, int status, TransactionDto dto) {
        if (key == null || key.isBlank()) return;
        try {
            idempotencyService.save(userId, key, hash, status, toJson(dto));
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate concurrent Idempotency-Key detected.");
        }
    }

    private LedgerGroup requireGroup(Long groupId) {
        return groupRepo.findById(groupId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group not found."));
    }

    private GroupMember requireMember(Long groupId, Long userId) {
        return memberRepo.findByGroupIdAndUserId(groupId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this group."));
    }

    private GroupMember requireAdmin(Long groupId, Long userId) {
        GroupMember member = requireMember(groupId, userId);
        if (!"ADMIN".equals(member.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only group ADMIN can perform this action.");
        }
        return member;
    }

    private Map<Long, User> loadUserMap(Set<Long> userIds) {
        Map<Long, User> map = new HashMap<>();
        for (User u : userRepo.findAllById(userIds)) {
            map.put(u.getId(), u);
        }
        return map;
    }

    private TransactionDto toTransactionDto(LedgerTransaction tx, List<LedgerEntry> entries, Map<Long, User> userMap) {
        return toTransactionDto(tx, entries, userMap, txRepo.existsByReversedTxId(tx.getId()));
    }

    private TransactionDto toTransactionDto(
            LedgerTransaction tx, List<LedgerEntry> entries, Map<Long, User> userMap, boolean alreadyReversed) {
        List<LedgerEntryDto> entryDtos = entries.stream()
                .map(e -> new LedgerEntryDto(
                        e.getId(), e.getUserId(),
                        userMap.containsKey(e.getUserId()) ? userMap.get(e.getUserId()).getName() : "User #" + e.getUserId(),
                        e.getAmountPaise()))
                .toList();
        String creator = userMap.containsKey(tx.getCreatedBy())
                ? userMap.get(tx.getCreatedBy()).getName()
                : "User #" + tx.getCreatedBy();
        return new TransactionDto(
                tx.getId(), tx.getType(), tx.getDescription(), tx.getTotalPaise(),
                tx.getSplitType(), tx.getCategory(), tx.getReversedTxId(),
                alreadyReversed, creator, tx.getCreatedAt(), entryDtos);
    }

    private String buildUpiLink(String upiId, String name, long amountPaise, String groupName) {
        if (upiId == null || upiId.isBlank()) return null;
        String amount = String.format(Locale.US, "%.2f", amountPaise / 100.0);
        return "upi://pay?pa=" + enc(upiId)
                + "&pn=" + enc(name)
                + "&am=" + amount
                + "&cu=INR"
                + "&tn=" + enc("SplitLedger: " + groupName);
    }

    private String enc(String val) {
        return URLEncoder.encode(val, StandardCharsets.UTF_8);
    }

    private String formatInr(long paise) {
        return String.format(Locale.US, "INR %.2f", paise / 100.0);
    }

    private String csvSafe(String val) {
        if (val == null) return "";
        String escaped = val.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("JSON serialization failed", ex);
        }
    }

    private <T> T fromJson(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            throw new IllegalStateException("JSON deserialization failed", ex);
        }
    }
}
