package com.example.wallet;

import com.example.wallet.web.dto.AccountResponse;
import com.example.wallet.web.dto.TransferResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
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
}
