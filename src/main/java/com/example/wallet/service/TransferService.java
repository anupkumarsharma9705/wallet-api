package com.example.wallet.service;

import com.example.wallet.domain.Transfer;
import com.example.wallet.error.ApiException;
import com.example.wallet.repo.TransferRepository;
import com.example.wallet.web.dto.TransferRequest;
import com.example.wallet.web.dto.TransferResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

@Service
public class TransferService {

    private static final int MAX_KEY_LENGTH = 128;

    private final TransferRepository transfers;
    private final TransferWriter writer;

    public TransferService(TransferRepository transfers, TransferWriter writer) {
        this.transfers = transfers;
        this.writer = writer;
    }

    public TransferResponse transfer(TransferRequest request, String idempotencyKeyHeader) {
        if (request.fromAccountId().equals(request.toAccountId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SAME_ACCOUNT",
                    "fromAccountId and toAccountId must differ");
        }

        String idempotencyKey = normalizeKey(idempotencyKeyHeader);
        String requestHash = requestHash(request);

        // Fast path: a completed replay needs no locks and no writes.
        if (idempotencyKey != null) {
            Optional<Transfer> existing = transfers.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return replay(existing.get(), requestHash);
            }
        }

        try {
            return writer.write(request, idempotencyKey, requestHash);
        } catch (DataIntegrityViolationException uniqueViolation) {
            if (idempotencyKey == null) {
                throw uniqueViolation;
            }
            Transfer existing = transfers.findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> uniqueViolation);
            return replay(existing, requestHash);
        }
    }

    private TransferResponse replay(Transfer existing, String requestHash) {
        if (!Objects.equals(existing.getRequestHash(), requestHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                    "Idempotency-Key was already used with a different request");
        }
        return TransferResponse.from(existing);
    }

    private String normalizeKey(String header) {
        if (header == null) {
            return null;
        }
        String key = header.trim();
        if (key.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must not be blank");
        }
        if (key.length() > MAX_KEY_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must be at most " + MAX_KEY_LENGTH + " characters");
        }
        return key;
    }

    private String requestHash(TransferRequest request) {
        String canonical = request.fromAccountId() + ":" + request.toAccountId() + ":" + request.amountPaise();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is not available", impossible);
        }
    }
}
