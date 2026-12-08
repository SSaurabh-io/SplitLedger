package com.splitledger.identity;

import com.splitledger.ledger.LedgerDtos.CreateExpenseRequest;
import com.splitledger.ledger.LedgerDtos.CreateGroupRequest;
import com.splitledger.ledger.LedgerDtos.GroupSummary;
import com.splitledger.ledger.LedgerDtos.SplitShareInput;
import com.splitledger.ledger.LedgerService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class DemoAuthController {

    public record DemoUserResponse(Long id, String name, String email, String upiId) {}

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CustomUserDetailsService userDetailsService;
    private final LedgerService ledgerService;

    public DemoAuthController(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            CustomUserDetailsService userDetailsService,
            LedgerService ledgerService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.userDetailsService = userDetailsService;
        this.ledgerService = ledgerService;
    }

    private final HttpSessionSecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    @PostMapping("/demo")
    public DemoUserResponse demoLogin(HttpServletRequest request, HttpServletResponse response) {
        User aarav = ensureUser("Aarav Mehta", "demo@splitledger.app", "aarav.mehta@okaxis");
        User meera = ensureUser("Meera Nair", "meera@demo.splitledger.app", "meera.nair@okicici");
        User rohan = ensureUser("Rohan Kapoor", "rohan@demo.splitledger.app", "rohan.kapoor@ybl");
        User kabir = ensureUser("Kabir Joshi", "kabir@demo.splitledger.app", "kabir.joshi@okhdfcbank");

        if (ledgerService.listMyGroups(aarav).isEmpty()) {
            GroupSummary group = ledgerService.createGroup(new CreateGroupRequest("Goa Weekend 2026", "INR"), aarav);
            Long groupId = group.id();
            ledgerService.addMemberByEmail(groupId, meera.getEmail(), aarav);
            ledgerService.addMemberByEmail(groupId, rohan.getEmail(), aarav);
            ledgerService.addMemberByEmail(groupId, kabir.getEmail(), aarav);

            List<SplitShareInput> equalAll = List.of(
                    new SplitShareInput(aarav.getId(), null, null),
                    new SplitShareInput(meera.getId(), null, null),
                    new SplitShareInput(rohan.getId(), null, null),
                    new SplitShareInput(kabir.getId(), null, null)
            );
            seedExpense(groupId, new CreateExpenseRequest("Beach Villa Stay (2 nights)", 1200000L, aarav.getId(), "EQUAL", "STAY", equalAll), aarav, "demo-seed-1");
            seedExpense(groupId, new CreateExpenseRequest("Seafood Dinner at Baga", 320000L, meera.getId(), "EQUAL", "FOOD", equalAll), meera, "demo-seed-2");

            List<SplitShareInput> exactSplits = List.of(
                    new SplitShareInput(aarav.getId(), 60000L, null),
                    new SplitShareInput(meera.getId(), 40000L, null),
                    new SplitShareInput(rohan.getId(), 40000L, null),
                    new SplitShareInput(kabir.getId(), 40000L, null)
            );
            seedExpense(groupId, new CreateExpenseRequest("Scooter Rentals & Fuel", 180000L, rohan.getId(), "EXACT", "TRAVEL", exactSplits), rohan, "demo-seed-3");

            List<SplitShareInput> pctSplits = List.of(
                    new SplitShareInput(aarav.getId(), null, new BigDecimal("25")),
                    new SplitShareInput(meera.getId(), null, new BigDecimal("25")),
                    new SplitShareInput(rohan.getId(), null, new BigDecimal("25")),
                    new SplitShareInput(kabir.getId(), null, new BigDecimal("25"))
            );
            seedExpense(groupId, new CreateExpenseRequest("Airport Cab & Tolls", 150000L, kabir.getId(), "PERCENTAGE", "TRAVEL", pctSplits), kabir, "demo-seed-4");
        }

        UserDetails details = userDetailsService.loadUserByUsername(aarav.getEmail());
        Authentication auth = new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);
        contextRepository.saveContext(ctx, request, response);

        return new DemoUserResponse(aarav.getId(), aarav.getName(), aarav.getEmail(), aarav.getUpiId());
    }

    private void seedExpense(Long groupId, CreateExpenseRequest req, User actor, String key) {
        ledgerService.recordExpense(groupId, req, key, actor);
    }

    private User ensureUser(String name, String email, String upiId) {
        return userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            User u = new User(name, email, passwordEncoder.encode("DemoPass@2026"));
            u.setUpiId(upiId);
            return userRepository.save(u);
        });
    }
}
