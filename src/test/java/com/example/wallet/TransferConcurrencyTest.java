package com.example.wallet;

import com.example.wallet.error.ApiError;
import com.example.wallet.web.dto.AccountResponse;
import com.example.wallet.web.dto.TransferRequest;
import com.example.wallet.web.dto.TransferResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class TransferConcurrencyTest extends ApiTestSupport {

    @Test
    void concurrentTransfersConserveMoney() throws Exception {
        AccountResponse from = createAccount("Concurrent From");
        AccountResponse to = createAccount("Concurrent To");
        deposit(from.id(), 10_000);

        int transferCount = 50;
        int threadCount = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<TransferResponse>>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < transferCount; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return transfer(from.id(), to.id(), 100);
                }));
            }
            start.countDown();

            for (Future<ResponseEntity<TransferResponse>> future : futures) {
                ResponseEntity<TransferResponse> response = future.get(30, TimeUnit.SECONDS);
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            }
        } finally {
            pool.shutdown();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }

        long finalFrom = balance(from.id()).balancePaise();
        long finalTo = balance(to.id()).balancePaise();

        assertThat(finalFrom).isEqualTo(5_000);
        assertThat(finalTo).isEqualTo(5_000);
        assertThat(finalFrom + finalTo).isEqualTo(10_000);
        assertThat(finalFrom).isGreaterThanOrEqualTo(0);
        assertThat(finalTo).isGreaterThanOrEqualTo(0);
    }

    @Test
    void concurrentSameKeyWithDifferentPayloadMovesMoneyOnce() throws Exception {
        AccountResponse firstFrom = createAccount("Race From 1");
        AccountResponse firstTo = createAccount("Race To 1");
        AccountResponse secondFrom = createAccount("Race From 2");
        AccountResponse secondTo = createAccount("Race To 2");
        deposit(firstFrom.id(), 10_000);
        deposit(secondFrom.id(), 10_000);
        String key = "race-" + UUID.randomUUID();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<ResponseEntity<ApiError>> first = pool.submit(() -> {
                start.await();
                return rest.exchange("/transfers", HttpMethod.POST,
                        new HttpEntity<>(new TransferRequest(firstFrom.id(), firstTo.id(), 1_000), headers(key)),
                        ApiError.class);
            });
            Future<ResponseEntity<ApiError>> second = pool.submit(() -> {
                start.await();
                return rest.exchange("/transfers", HttpMethod.POST,
                        new HttpEntity<>(new TransferRequest(secondFrom.id(), secondTo.id(), 1_000), headers(key)),
                        ApiError.class);
            });
            start.countDown();

            ResponseEntity<ApiError> firstResponse = first.get(30, TimeUnit.SECONDS);
            ResponseEntity<ApiError> secondResponse = second.get(30, TimeUnit.SECONDS);

            assertThat(List.of(firstResponse.getStatusCode(), secondResponse.getStatusCode()))
                    .containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);
            ResponseEntity<ApiError> conflict = firstResponse.getStatusCode() == HttpStatus.CONFLICT
                    ? firstResponse : secondResponse;
            assertThat(conflict.getBody()).isNotNull();
            assertThat(conflict.getBody().code()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        } finally {
            pool.shutdown();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }

        long firstFromBalance = balance(firstFrom.id()).balancePaise();
        long firstToBalance = balance(firstTo.id()).balancePaise();
        long secondFromBalance = balance(secondFrom.id()).balancePaise();
        long secondToBalance = balance(secondTo.id()).balancePaise();

        assertThat(firstFromBalance + firstToBalance + secondFromBalance + secondToBalance).isEqualTo(20_000);
        assertThat(Math.max(firstFromBalance, secondFromBalance)).isEqualTo(10_000);
        assertThat(Math.min(firstFromBalance, secondFromBalance)).isEqualTo(9_000);
        assertThat(Math.max(firstToBalance, secondToBalance)).isEqualTo(1_000);
        assertThat(Math.min(firstToBalance, secondToBalance)).isZero();
    }

    @Test
    void bidirectionalTransfersConserveMoneyAndDoNotDeadlock() throws Exception {
        AccountResponse first = createAccount("Bidirectional 1");
        AccountResponse second = createAccount("Bidirectional 2");
        deposit(first.id(), 10_000);
        deposit(second.id(), 10_000);

        int transferCount = 50;
        int threadCount = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<TransferResponse>>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < transferCount; i++) {
                boolean forward = i % 2 == 0;
                futures.add(pool.submit(() -> {
                    start.await();
                    return forward
                            ? transfer(first.id(), second.id(), 100)
                            : transfer(second.id(), first.id(), 100);
                }));
            }
            start.countDown();

            for (Future<ResponseEntity<TransferResponse>> future : futures) {
                ResponseEntity<TransferResponse> response = future.get(30, TimeUnit.SECONDS);
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            }
        } finally {
            pool.shutdown();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }

        long firstBalance = balance(first.id()).balancePaise();
        long secondBalance = balance(second.id()).balancePaise();

        assertThat(firstBalance).isEqualTo(10_000);
        assertThat(secondBalance).isEqualTo(10_000);
        assertThat(firstBalance + secondBalance).isEqualTo(20_000);
        assertThat(firstBalance).isGreaterThanOrEqualTo(0);
        assertThat(secondBalance).isGreaterThanOrEqualTo(0);
    }
}
