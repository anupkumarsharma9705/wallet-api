package com.example.wallet.service;

import com.example.wallet.domain.Account;
import com.example.wallet.error.ApiException;
import com.example.wallet.repo.AccountRepository;
import com.example.wallet.web.dto.AccountResponse;
import com.example.wallet.web.dto.BalanceResponse;
import com.example.wallet.web.dto.CreateAccountRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class WalletService {

    private final AccountRepository accounts;

    public WalletService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Transactional
    public AccountResponse createAccount(CreateAccountRequest request) {
        Account account = accounts.save(new Account(request.ownerName().trim(), Instant.now()));
        return AccountResponse.from(account);
    }

    @Transactional
    public AccountResponse deposit(long accountId, long amountPaise) {
        Account account = accounts.findByIdForUpdate(accountId)
                .orElseThrow(() -> ApiException.accountNotFound(accountId));
        try {
            account.credit(amountPaise);
        } catch (ArithmeticException overflow) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "AMOUNT_OVERFLOW",
                    "Deposit would overflow the account balance");
        }
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public BalanceResponse getBalance(long accountId) {
        Account account = accounts.findById(accountId)
                .orElseThrow(() -> ApiException.accountNotFound(accountId));
        return new BalanceResponse(account.getId(), account.getBalancePaise());
    }
}
