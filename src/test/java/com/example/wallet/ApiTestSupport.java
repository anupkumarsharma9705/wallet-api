package com.example.wallet;

import com.example.wallet.error.ApiError;
import com.example.wallet.web.dto.AccountResponse;
import com.example.wallet.web.dto.BalanceResponse;
import com.example.wallet.web.dto.CreateAccountRequest;
import com.example.wallet.web.dto.DepositRequest;
import com.example.wallet.web.dto.TransferRequest;
import com.example.wallet.web.dto.TransferResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

public abstract class ApiTestSupport {

    @Autowired
    protected TestRestTemplate rest;

    protected AccountResponse createAccount(String ownerName) {
        ResponseEntity<AccountResponse> response = rest.postForEntity(
                "/accounts", new CreateAccountRequest(ownerName), AccountResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    protected AccountResponse deposit(long accountId, long amountPaise) {
        ResponseEntity<AccountResponse> response = rest.postForEntity(
                "/accounts/{id}/deposits",
                new DepositRequest(amountPaise),
                AccountResponse.class,
                accountId);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    protected BalanceResponse balance(long accountId) {
        ResponseEntity<BalanceResponse> response = rest.getForEntity(
                "/accounts/{id}/balance", BalanceResponse.class, accountId);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    protected ResponseEntity<TransferResponse> transfer(long fromAccountId, long toAccountId, long amountPaise) {
        return transfer(fromAccountId, toAccountId, amountPaise, null);
    }

    protected ResponseEntity<TransferResponse> transfer(long fromAccountId,
                                                        long toAccountId,
                                                        long amountPaise,
                                                        String idempotencyKey) {
        return rest.exchange(
                "/transfers",
                HttpMethod.POST,
                new HttpEntity<>(new TransferRequest(fromAccountId, toAccountId, amountPaise), headers(idempotencyKey)),
                TransferResponse.class);
    }

    protected ResponseEntity<ApiError> transferExpectingError(long fromAccountId,
                                                               long toAccountId,
                                                               long amountPaise,
                                                               String idempotencyKey) {
        return rest.exchange(
                "/transfers",
                HttpMethod.POST,
                new HttpEntity<>(new TransferRequest(fromAccountId, toAccountId, amountPaise), headers(idempotencyKey)),
                ApiError.class);
    }

    protected HttpHeaders headers(String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        return headers;
    }

    protected ResponseEntity<ApiError> postJsonExpectingError(String path, String json, HttpHeaders headers) {
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange(
                path,
                HttpMethod.POST,
                new HttpEntity<>(json, headers),
                ApiError.class);
    }
}
