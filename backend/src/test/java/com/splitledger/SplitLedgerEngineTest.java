package com.splitledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.splitledger.identity.User;
import com.splitledger.identity.UserRepository;
import com.splitledger.ledger.*;
import com.splitledger.ledger.LedgerDtos.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
class SplitLedgerEngineTest {

    @Autowired private LedgerService ledgerService;
    @Autowired private UserRepository userRepo;
    @Autowired private PasswordEncoder encoder;

    @Test
    void equalSplitDistributesRemainderDeterministicallyWithZeroPaiseLoss() {
        Map<Long, Long> shares = PaiseSplitCalculator.splitEqual(10000L, List.of(3L, 1L, 2L));
        assertThat(shares.get(1L)).isEqualTo(3334L);
        assertThat(shares.get(2L)).isEqualTo(3333L);
        assertThat(shares.get(3L)).isEqualTo(3333L);
        assertThat(shares.values().stream().mapToLong(Long::longValue).sum()).isEqualTo(10000L);
    }

    @Test
    void percentageSplitBalancesExactPaiseTotal() {
        Map<Long, Long> shares = PaiseSplitCalculator.splitPercentage(
                10000L,
                Map.of(1L, new BigDecimal("33.33"), 2L, new BigDecimal("33.33"), 3L, new BigDecimal("33.34"))
        );
        assertThat(shares.values().stream().mapToLong(Long::longValue).sum()).isEqualTo(10000L);
    }

    @Test
    void debtSimplifierMinimizesTransfersAndConservesNetZero() {
        DebtSimplifier.SimplificationPlan plan = DebtSimplifier.simplify(
                Map.of(1L, 36666L, 2L, -3333L, 3L, -33333L)
        );
        assertThat(plan.simplifiedTransferCount()).isEqualTo(2);
        long totalMoved = plan.transfers().stream().mapToLong(DebtSimplifier.Transfer::amountPaise).sum();
        assertThat(totalMoved).isEqualTo(36666L);
    }

    @Test
    void doubleEntryLedgerReversalAndIdempotencyWorkEndToEnd() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User aarav = userRepo.save(new User("Aarav", "aarav-" + suffix + "@test.com", encoder.encode("pass12345")));
        aarav.setUpiId("aarav@okaxis");
        userRepo.save(aarav);
        User riya = userRepo.save(new User("Riya", "riya-" + suffix + "@test.com", encoder.encode("pass12345")));
        User kabir = userRepo.save(new User("Kabir", "kabir-" + suffix + "@test.com", encoder.encode("pass12345")));

        GroupSummary group = ledgerService.createGroup(new CreateGroupRequest("Goa Trip " + suffix, "INR"), aarav);
        ledgerService.addMemberByEmail(group.id(), riya.getEmail(), aarav);
        ledgerService.addMemberByEmail(group.id(), kabir.getEmail(), aarav);

        String idemKey = "idem-" + suffix;
        CreateExpenseRequest cab = new CreateExpenseRequest("Cab", 100000L, aarav.getId(), "EQUAL", "TRAVEL", List.of());
        TransactionResult first = ledgerService.recordExpense(group.id(), cab, idemKey, aarav);
        TransactionResult replay = ledgerService.recordExpense(group.id(), cab, idemKey, aarav);

        assertThat(first.idempotentReplay()).isFalse();
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.transaction().id()).isEqualTo(first.transaction().id());

        CreateExpenseRequest differentPayload = new CreateExpenseRequest("Hotel", 200000L, aarav.getId(), "EQUAL", "STAY", List.of());
        assertThatThrownBy(() -> ledgerService.recordExpense(group.id(), differentPayload, idemKey, aarav))
                .isInstanceOf(ResponseStatusException.class);

        GroupDashboardResponse dash = ledgerService.getGroupDashboard(group.id(), aarav);
        assertThat(dash.auditProof().balanced()).isTrue();
        assertThat(dash.auditProof().netSumPaise()).isEqualTo(0L);
        assertThat(dash.simplifiedTransfers()).hasSize(2);
        assertThat(dash.simplifiedTransfers().get(0).upiDeepLink()).contains("upi://pay?pa=aarav%40okaxis");

        ledgerService.reverseTransaction(group.id(), first.transaction().id(), aarav);
        GroupDashboardResponse afterReverse = ledgerService.getGroupDashboard(group.id(), aarav);
        assertThat(afterReverse.simplifiedTransfers()).isEmpty();
        assertThat(afterReverse.auditProof().balanced()).isTrue();
    }

    @Test
    void concurrentIdempotentRequestsNeverDoubleCharge() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User u1 = userRepo.save(new User("U1", "u1-" + suffix + "@test.com", encoder.encode("pass12345")));
        User u2 = userRepo.save(new User("U2", "u2-" + suffix + "@test.com", encoder.encode("pass12345")));
        GroupSummary group = ledgerService.createGroup(new CreateGroupRequest("Conc " + suffix, "INR"), u1);
        ledgerService.addMemberByEmail(group.id(), u2.getEmail(), u1);

        String sharedKey = "concurrent-" + suffix;
        CreateExpenseRequest req = new CreateExpenseRequest("Dinner", 50000L, u1.getId(), "EQUAL", "FOOD", List.of());

        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            List<Callable<Object>> tasks = java.util.stream.IntStream.range(0, 6)
                    .mapToObj(i -> (Callable<Object>) () -> {
                        try {
                            return ledgerService.recordExpense(group.id(), req, sharedKey, u1);
                        } catch (Exception ex) {
                            return ex;
                        }
                    }).toList();
            List<Future<Object>> futures = pool.invokeAll(tasks);
            for (Future<Object> f : futures) {
                f.get();
            }
        }

        GroupDashboardResponse dash = ledgerService.getGroupDashboard(group.id(), u1);
        assertThat(dash.transactions()).hasSize(1);
        assertThat(dash.auditProof().balanced()).isTrue();
    }
}
