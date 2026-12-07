package com.example.wallet;

import com.example.wallet.error.ApiError;
import com.example.wallet.web.dto.AccountResponse;
import com.example.wallet.web.dto.TransferResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WalletApiIntegrationTest extends ApiTestSupport {

    @Test
    void transferMovesMoneyAndUpdatesBothBalances() {
        AccountResponse from = createAccount("Asha");
        AccountResponse to = createAccount("Ravi");
        assertThat(from.balancePaise()).isZero();

        deposit(from.id(), 10_000);

        ResponseEntity<TransferResponse> response = transfer(from.id(), to.id(), 3_000);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        TransferResponse body = response.getBody();
        assertThat(body.transferId()).isPositive();
        assertThat(body.fromBalancePaise()).isEqualTo(7_000);
        assertThat(body.toBalancePaise()).isEqualTo(3_000);
        assertThat(balance(from.id()).balancePaise()).isEqualTo(7_000);
        assertThat(balance(to.id()).balancePaise()).isEqualTo(3_000);
    }

    @Test
    void transferIsRefusedWhenBalanceWouldGoNegative() {
        AccountResponse from = createAccount("Asha");
        AccountResponse to = createAccount("Ravi");
        deposit(from.id(), 1_000);

        ResponseEntity<ApiError> response = transferExpectingError(from.id(), to.id(), 1_500, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(balance(from.id()).balancePaise()).isEqualTo(1_000);
        assertThat(balance(to.id()).balancePaise()).isZero();
    }

    @Test
    void repeatedIdempotencyKeyDoesNotMoveMoneyTwice() {
        AccountResponse from = createAccount("Asha");
        AccountResponse to = createAccount("Ravi");
        deposit(from.id(), 10_000);
        String key = "replay-" + UUID.randomUUID();

        ResponseEntity<TransferResponse> first = transfer(from.id(), to.id(), 3_000, key);
        ResponseEntity<TransferResponse> second = transfer(from.id(), to.id(), 3_000, key);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(second.getBody()).isNotNull();
        assertThat(second.getBody().transferId()).isEqualTo(first.getBody().transferId());
        assertThat(balance(from.id()).balancePaise()).isEqualTo(7_000);
        assertThat(balance(to.id()).balancePaise()).isEqualTo(3_000);
    }

    @Test
    void reusingIdempotencyKeyWithDifferentPayloadIsRejected() {
        AccountResponse from = createAccount("Asha");
        AccountResponse to = createAccount("Ravi");
        deposit(from.id(), 10_000);
        String key = "reuse-" + UUID.randomUUID();

        ResponseEntity<TransferResponse> first = transfer(from.id(), to.id(), 3_000, key);
        ResponseEntity<ApiError> second = transferExpectingError(from.id(), to.id(), 2_000, key);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(second.getBody()).isNotNull();
        assertThat(second.getBody().code()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(balance(from.id()).balancePaise()).isEqualTo(7_000);
        assertThat(balance(to.id()).balancePaise()).isEqualTo(3_000);
    }

    @Test
    void selfTransferIsRejected() {
        AccountResponse account = createAccount("Asha");
        deposit(account.id(), 1_000);

        ResponseEntity<ApiError> response = transferExpectingError(account.id(), account.id(), 100, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("SAME_ACCOUNT");
        assertThat(balance(account.id()).balancePaise()).isEqualTo(1_000);
    }

    @Test
    void missingAccountReturns404() {
        AccountResponse account = createAccount("Asha");
        deposit(account.id(), 1_000);

        ResponseEntity<ApiError> transfer = transferExpectingError(account.id(), 999_999L, 100, null);

        assertThat(transfer.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(transfer.getBody()).isNotNull();
        assertThat(transfer.getBody().code()).isEqualTo("ACCOUNT_NOT_FOUND");
        assertThat(balance(account.id()).balancePaise()).isEqualTo(1_000);
    }

    @Test
    void depositMustBePositive() {
        AccountResponse account = createAccount("Asha");

        ResponseEntity<ApiError> response = rest.postForEntity(
                "/accounts/{id}/deposits", new com.example.wallet.web.dto.DepositRequest(0), ApiError.class, account.id());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("VALIDATION_ERROR");
        assertThat(balance(account.id()).balancePaise()).isZero();
    }
}
