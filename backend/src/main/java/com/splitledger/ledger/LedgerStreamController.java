package com.splitledger.ledger;

import com.splitledger.identity.User;
import com.splitledger.identity.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/groups")
public class LedgerStreamController {

    private final LedgerService ledgerService;
    private final LedgerStreamService streamService;
    private final UserRepository userRepository;

    public LedgerStreamController(
            LedgerService ledgerService,
            LedgerStreamService streamService,
            UserRepository userRepository) {
        this.ledgerService = ledgerService;
        this.streamService = streamService;
        this.userRepository = userRepository;
    }

    @GetMapping(value = "/{groupId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable Long groupId, Authentication auth) {
        User user = userRepository.findByEmailIgnoreCase(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
        ledgerService.getGroupDashboard(groupId, user);
        return streamService.subscribe(groupId);
    }
}
