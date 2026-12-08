package com.splitledger.ledger;

import com.splitledger.identity.User;
import com.splitledger.identity.UserRepository;
import com.splitledger.ledger.LedgerDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/groups")
public class LedgerController {

    private final LedgerService ledgerService;
    private final UserRepository userRepository;

    public LedgerController(LedgerService ledgerService, UserRepository userRepository) {
        this.ledgerService = ledgerService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public List<GroupSummary> listGroups(Authentication auth) {
        return ledgerService.listMyGroups(requireUser(auth));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupSummary createGroup(@Valid @RequestBody CreateGroupRequest req, Authentication auth) {
        return ledgerService.createGroup(req, requireUser(auth));
    }

    @GetMapping("/{groupId}")
    public GroupDashboardResponse getDashboard(@PathVariable Long groupId, Authentication auth) {
        return ledgerService.getGroupDashboard(groupId, requireUser(auth));
    }

    @PostMapping("/{groupId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public MemberBalance addMember(
            @PathVariable Long groupId,
            @Valid @RequestBody AddMemberRequest req,
            Authentication auth) {
        return ledgerService.addMemberByEmail(groupId, req.email(), requireUser(auth));
    }

    @DeleteMapping("/{groupId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(
            @PathVariable Long groupId,
            @PathVariable Long userId,
            Authentication auth) {
        ledgerService.removeMember(groupId, userId, requireUser(auth));
    }

    @PostMapping("/{groupId}/expenses")
    public ResponseEntity<TransactionDto> addExpense(
            @PathVariable Long groupId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateExpenseRequest req,
            Authentication auth) {
        TransactionResult res = ledgerService.recordExpense(groupId, req, idempotencyKey, requireUser(auth));
        HttpStatus status = res.idempotentReplay() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .header("X-Idempotent-Replay", String.valueOf(res.idempotentReplay()))
                .body(res.transaction());
    }

    @PostMapping("/{groupId}/settlements")
    public ResponseEntity<TransactionDto> settle(
            @PathVariable Long groupId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateSettlementRequest req,
            Authentication auth) {
        TransactionResult res = ledgerService.recordSettlement(groupId, req, idempotencyKey, requireUser(auth));
        HttpStatus status = res.idempotentReplay() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .header("X-Idempotent-Replay", String.valueOf(res.idempotentReplay()))
                .body(res.transaction());
    }

    @PostMapping("/{groupId}/transactions/{txId}/reverse")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionDto reverseTransaction(
            @PathVariable Long groupId,
            @PathVariable Long txId,
            Authentication auth) {
        return ledgerService.reverseTransaction(groupId, txId, requireUser(auth));
    }

    @GetMapping("/{groupId}/export-csv")
    public ResponseEntity<String> exportCsv(@PathVariable Long groupId, Authentication auth) {
        String csv = ledgerService.exportCsv(groupId, requireUser(auth));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=splitledger-group-" + groupId + ".csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv);
    }

    private User requireUser(Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not signed in");
        }
        return userRepository.findByEmailIgnoreCase(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
    }
}
