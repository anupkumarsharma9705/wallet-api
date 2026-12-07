package com.example.wallet.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;

public record DepositRequest(
        @Positive(message = "amountPaise must be positive")
        @Max(value = 1_000_000_000_000L, message = "amountPaise is too large")
        long amountPaise) {
}
