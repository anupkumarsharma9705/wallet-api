package com.example.wallet.web;

import com.example.wallet.service.WalletService;
import com.example.wallet.web.dto.AccountResponse;
import com.example.wallet.web.dto.BalanceResponse;
import com.example.wallet.web.dto.CreateAccountRequest;
import com.example.wallet.web.dto.DepositRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse createAccount(@Valid @RequestBody CreateAccountRequest request) {
        return walletService.createAccount(request);
    }

    @PostMapping("/accounts/{id}/deposits")
    public AccountResponse deposit(@PathVariable long id, @Valid @RequestBody DepositRequest request) {
        return walletService.deposit(id, request.amountPaise());
    }

    @GetMapping("/accounts/{id}/balance")
    public BalanceResponse balance(@PathVariable long id) {
        return walletService.getBalance(id);
    }
}
