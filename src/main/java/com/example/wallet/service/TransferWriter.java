package com.example.wallet.service;

import com.example.wallet.domain.Account;
import com.example.wallet.domain.Transfer;
import com.example.wallet.error.ApiException;
import com.example.wallet.repo.AccountRepository;
import com.example.wallet.repo.TransferRepository;
import com.example.wallet.web.dto.TransferRequest;
import com.example.wallet.web.dto.TransferResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;

/**
 * Owns the transaction that moves money. Kept separate from TransferService so
 * the public idempotency orchestration runs outside the transaction and can
 * catch a unique-key violation after the transaction has rolled back.
 */
@Service
public class TransferWriter {

    private final AccountRepository accounts;
    private final TransferRepository transfers;

    public TransferWriter(AccountRepository accounts, TransferRepository transfers) {
        this.accounts = accounts;
        this.transfers = transfers;
    }

    @Transactional
    public TransferResponse write(TransferRequest request, String idempotencyKey, String requestHash) {
        long fromId = request.fromAccountId();
        long toId = request.toAccountId();

        // Always lock in ascending id order so opposite transfers cannot deadlock.
        long lowerId = Math.min(fromId, toId);
        long higherId = Math.max(fromId, toId);
        Account lower = accounts.findByIdForUpdate(lowerId)
                .orElseThrow(() -> ApiException.accountNotFound(lowerId));
        Account higher = accounts.findByIdForUpdate(higherId)
                .orElseThrow(() -> ApiException.accountNotFound(higherId));

        Account from = fromId == lowerId ? lower : higher;
        Account to = toId == lowerId ? lower : higher;

        // Re-check after locking: a concurrent duplicate may have committed while
        // this request was waiting for the row locks.
        if (idempotencyKey != null) {
            Optional<Transfer> existing = transfers.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return replay(existing.get(), requestHash);
            }
        }

        if (from.getBalancePaise() < request.amountPaise()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_FUNDS",
                    "Transfer would take the balance below zero");
        }

        try {
            from.debit(request.amountPaise());
            to.credit(request.amountPaise());
        } catch (ArithmeticException overflow) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "AMOUNT_OVERFLOW",
                    "Transfer would overflow an account balance");
        }

        Transfer transfer = new Transfer(
                fromId,
                toId,
                request.amountPaise(),
                from.getBalancePaise(),
                to.getBalancePaise(),
                idempotencyKey,
                requestHash,
                Instant.now().truncatedTo(ChronoUnit.MICROS));

        transfers.saveAndFlush(transfer);
        return TransferResponse.from(transfer);
    }

    private TransferResponse replay(Transfer existing, String requestHash) {
        if (!Objects.equals(existing.getRequestHash(), requestHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                    "Idempotency-Key was already used with a different request");
        }
        return TransferResponse.from(existing);
    }
}
