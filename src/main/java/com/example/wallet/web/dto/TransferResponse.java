package com.example.wallet.web.dto;

import com.example.wallet.domain.Transfer;

import java.time.Instant;

public record TransferResponse(
        long transferId,
        long fromAccountId,
        long toAccountId,
        long amountPaise,
        long fromBalancePaise,
        long toBalancePaise,
        Instant createdAt) {

    public static TransferResponse from(Transfer transfer) {
        return new TransferResponse(
                transfer.getId(),
                transfer.getFromAccountId(),
                transfer.getToAccountId(),
                transfer.getAmountPaise(),
                transfer.getFromBalanceAfter(),
                transfer.getToBalanceAfter(),
                transfer.getCreatedAt());
    }
}
