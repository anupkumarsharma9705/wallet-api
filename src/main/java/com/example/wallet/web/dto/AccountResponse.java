package com.example.wallet.web.dto;

import com.example.wallet.domain.Account;

public record AccountResponse(long id, String ownerName, long balancePaise) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getOwnerName(), account.getBalancePaise());
    }
}
