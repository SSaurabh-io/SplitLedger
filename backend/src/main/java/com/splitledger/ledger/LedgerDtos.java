package com.splitledger.ledger;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class LedgerDtos {

    private LedgerDtos() {}

    public record CreateGroupRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 10) String currency) {}

    public record AddMemberRequest(@NotBlank String email) {}

    public record SplitShareInput(
            @NotNull Long userId,
            Long exactPaise,
            BigDecimal percentage) {}

    public record CreateExpenseRequest(
            @NotBlank @Size(max = 255) String description,
            @Positive long totalPaise,
            @NotNull Long paidByUserId,
            @NotBlank String splitType,
            String category,
            List<SplitShareInput> splits) {}

    public record CreateSettlementRequest(
            @NotNull Long fromUserId,
            @NotNull Long toUserId,
            @Positive long amountPaise,
            String note) {}

    public record GroupSummary(
            Long id,
            String name,
            String currency,
            String myRole,
            int memberCount,
            long myNetBalancePaise,
            long version,
            OffsetDateTime createdAt) {}

    public record MemberBalance(
            Long userId,
            String name,
            String email,
            String role,
            String upiId,
            long netBalancePaise) {}

    public record SimplifiedTransferDto(
            Long fromUserId,
            String fromName,
            Long toUserId,
            String toName,
            String toUpiId,
            long amountPaise,
            String upiDeepLink) {}

    public record LedgerEntryDto(
            Long id,
            Long userId,
            String userName,
            long amountPaise) {}

    public record TransactionDto(
            Long id,
            String type,
            String description,
            long totalPaise,
            String splitType,
            String category,
            Long reversedTxId,
            boolean alreadyReversed,
            String createdByName,
            OffsetDateTime createdAt,
            List<LedgerEntryDto> entries) {}

    public record CategorySpendDto(String category, long totalPaise) {}

    public record AuditProofDto(
            boolean balanced,
            long totalCreditsPaise,
            long totalDebitsPaise,
            long netSumPaise,
            int totalEntries,
            long ledgerVersion) {}

    public record GroupDashboardResponse(
            Long id,
            String name,
            String currency,
            String myRole,
            long version,
            long totalSpendPaise,
            int naiveTransferCount,
            int simplifiedTransferCount,
            List<MemberBalance> members,
            List<SimplifiedTransferDto> simplifiedTransfers,
            List<CategorySpendDto> categoryBreakdown,
            List<TransactionDto> transactions,
            AuditProofDto auditProof) {}

    public record TransactionResult(
            TransactionDto transaction,
            boolean idempotentReplay) {}
}
