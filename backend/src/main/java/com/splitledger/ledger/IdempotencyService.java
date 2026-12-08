package com.splitledger.ledger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class IdempotencyService {

    private final IdempotencyRecordRepository repository;

    public IdempotencyService(IdempotencyRecordRepository repository) {
        this.repository = repository;
    }

    public String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public Optional<IdempotencyRecord> checkExisting(Long userId, String key, String requestHash) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        Optional<IdempotencyRecord> existing = repository.findByUserIdAndIdempotencyKey(userId, key.trim());
        if (existing.isPresent() && !existing.get().getRequestHash().equals(requestHash)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency-Key was already used with a different request payload."
            );
        }
        return existing;
    }

    public void save(Long userId, String key, String requestHash, int status, String responseBody) {
        if (key == null || key.isBlank()) {
            return;
        }
        repository.save(new IdempotencyRecord(userId, key.trim(), requestHash, status, responseBody));
    }
}
