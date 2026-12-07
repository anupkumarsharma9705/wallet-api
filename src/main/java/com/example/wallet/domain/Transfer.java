package com.example.wallet.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "transfers")
public class Transfer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_account_id", nullable = false)
    private long fromAccountId;

    @Column(name = "to_account_id", nullable = false)
    private long toAccountId;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "from_balance_after", nullable = false)
    private long fromBalanceAfter;

    @Column(name = "to_balance_after", nullable = false)
    private long toBalanceAfter;

    @Column(name = "idempotency_key", length = 128, unique = true)
    private String idempotencyKey;

    @Column(name = "request_hash", length = 64)
    private String requestHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Transfer() {
    }

    public Transfer(long fromAccountId,
                    long toAccountId,
                    long amountPaise,
                    long fromBalanceAfter,
                    long toBalanceAfter,
                    String idempotencyKey,
                    String requestHash,
                    Instant createdAt) {
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.amountPaise = amountPaise;
        this.fromBalanceAfter = fromBalanceAfter;
        this.toBalanceAfter = toBalanceAfter;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public long getFromAccountId() {
        return fromAccountId;
    }

    public long getToAccountId() {
        return toAccountId;
    }

    public long getAmountPaise() {
        return amountPaise;
    }

    public long getFromBalanceAfter() {
        return fromBalanceAfter;
    }

    public long getToBalanceAfter() {
        return toBalanceAfter;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
