# Wallet API

A small wallet service built with Java 21 and Spring Boot. Accounts hold a balance in integer
paise; deposits and transfers are checked so a balance can never go below zero.

It implements the core brief plus all three stretches: idempotency keys on transfers, a
concurrent-transfer conservation test, and persistence across a restart.

## Run it

Requires **Java 21**. Maven is not required; the Maven wrapper is committed.

macOS / Linux:

```bash
./mvnw spring-boot:run
```

Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

The API listens on <http://localhost:8080>. Data is written to `./data/wallet.mv.db`.
To start from a clean database, stop the app and delete the `data/` directory.

## Try it

These commands assume a clean database, so account ids start at 1. Run them from bash or Git Bash.

```bash
# Create two accounts
curl -s -X POST http://localhost:8080/accounts \
  -H "Content-Type: application/json" \
  -d '{"ownerName":"Asha"}'
# {"id":1,"ownerName":"Asha","balancePaise":0}

curl -s -X POST http://localhost:8080/accounts \
  -H "Content-Type: application/json" \
  -d '{"ownerName":"Ravi"}'
# {"id":2,"ownerName":"Ravi","balancePaise":0}

# Deposit 10,000 paise into Asha's account
curl -s -X POST http://localhost:8080/accounts/1/deposits \
  -H "Content-Type: application/json" \
  -d '{"amountPaise":10000}'
# {"id":1,"ownerName":"Asha","balancePaise":10000}

# Transfer 3,000 paise from Asha to Ravi
curl -s -X POST http://localhost:8080/transfers \
  -H "Content-Type: application/json" \
  -d '{"fromAccountId":1,"toAccountId":2,"amountPaise":3000}'
# {"transferId":1,"fromAccountId":1,"toAccountId":2,"amountPaise":3000,
#  "fromBalancePaise":7000,"toBalancePaise":3000,
#  "createdAt":"2026-12-07T15:09:02.584706Z"}

# Read both balances
curl -s http://localhost:8080/accounts/1/balance
# {"accountId":1,"balancePaise":7000}

curl -s http://localhost:8080/accounts/2/balance
# {"accountId":2,"balancePaise":3000}

# Try to overdraw: 8,000 from a 7,000 balance
curl -s -i -X POST http://localhost:8080/transfers \
  -H "Content-Type: application/json" \
  -d '{"fromAccountId":1,"toAccountId":2,"amountPaise":8000}'
# HTTP/1.1 422
# {"code":"INSUFFICIENT_FUNDS","message":"Transfer would take the balance below zero"}

# Both balances are unchanged
curl -s http://localhost:8080/accounts/1/balance
# {"accountId":1,"balancePaise":7000}

curl -s http://localhost:8080/accounts/2/balance
# {"accountId":2,"balancePaise":3000}
```

### Idempotency

Repeat the same transfer with the same `Idempotency-Key` and money moves once. The response is the
original transfer, including the original balances.

Idempotency is implemented on `POST /transfers`, which is where duplicate money movement matters
most. Deposits are not idempotent: retrying `POST /accounts/{id}/deposits` credits the account
again. Deposit idempotency was outside the core brief and is not wired to this header.

```bash
# First request: moves 1,000 paise and returns transferId 2
curl -s -X POST http://localhost:8080/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-key-1" \
  -d '{"fromAccountId":1,"toAccountId":2,"amountPaise":1000}'
# {"transferId":2,"fromAccountId":1,"toAccountId":2,"amountPaise":1000,
#  "fromBalancePaise":6000,"toBalancePaise":4000,
#  "createdAt":"2026-12-07T15:09:17.744839Z"}

# Same key and same payload: same transferId, balances unchanged
curl -s -X POST http://localhost:8080/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-key-1" \
  -d '{"fromAccountId":1,"toAccountId":2,"amountPaise":1000}'
# {"transferId":2,"fromAccountId":1,"toAccountId":2,"amountPaise":1000,
#  "fromBalancePaise":6000,"toBalancePaise":4000,
#  "createdAt":"2026-12-07T15:09:17.744839Z"}

# Same key, different payload: refused
curl -s -i -X POST http://localhost:8080/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-key-1" \
  -d '{"fromAccountId":1,"toAccountId":2,"amountPaise":2000}'
# HTTP/1.1 409
# {"code":"IDEMPOTENCY_KEY_REUSED","message":"Idempotency-Key was already used with a different request"}
```

> Windows PowerShell 5.1 strips quotes from inline JSON passed to native commands. Use Git Bash/WSL
> for the examples above, or run `curl.exe --%` with escaped JSON quotes
> (`-d "{\"ownerName\":\"Asha\"}"`), which is how the verification below was run.

## API

| Method | Path | Body | Success | Errors |
|---|---|---|---|---|
| `POST` | `/accounts` | `{"ownerName":"Asha"}` | `201` account | `400` validation |
| `POST` | `/accounts/{id}/deposits` | `{"amountPaise":10000}` | `200` account | `400` validation/overflow, `404` account |
| `GET` | `/accounts/{id}/balance` | none | `200` balance | `404` account |
| `POST` | `/transfers` | `{"fromAccountId":1,"toAccountId":2,"amountPaise":3000}` | `201` transfer | `400` validation/self-transfer/overflow, `404` account, `422` insufficient funds, `409` key reuse |

`POST /transfers` also accepts an optional `Idempotency-Key` header, up to 128 characters. A header
that is present but empty or whitespace-only is rejected with `400 INVALID_IDEMPOTENCY_KEY`; only an
absent header means "no key". Deposits do not currently accept this header.

A `405` response includes an `Allow` header listing the supported methods. Error responses always use
`application/json`, including when the request's `Accept` header does not include JSON: error paths
keep their real status (for example `404 ACCOUNT_NOT_FOUND`) and JSON body, while a successful
response that cannot satisfy `Accept` returns `406 NOT_ACCEPTABLE` in JSON.

Errors have the shape `{"code":"...","message":"..."}`. Codes: `VALIDATION_ERROR`,
`INVALID_REQUEST`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE`, `NOT_ACCEPTABLE`,
`ACCOUNT_NOT_FOUND`, `SAME_ACCOUNT`, `INSUFFICIENT_FUNDS`, `AMOUNT_OVERFLOW`,
`INVALID_IDEMPOTENCY_KEY`, `IDEMPOTENCY_KEY_REUSED`, `INTERNAL_ERROR`.

## How it works

- **Integer money.** `balance_paise` and `amount_paise` are `BIGINT`, so there is no floating point
  or currency rounding. All API amounts are in paise. JSON numbers must be integers: fractional
  values such as `100.9` for an amount or account id return `400 INVALID_REQUEST` and move no money.
- **One transaction per transfer.** `TransferWriter` locks both account rows with
  `PESSIMISTIC_WRITE`, checks the debit balance, updates both accounts, and inserts the transfer row
  in a single transaction. A failure rolls back both sides.
- **Deterministic lock order.** Rows are always locked in ascending account id order, so two
  opposite transfers cannot deadlock.
- **Database backstop.** `schema.sql` includes `CHECK (balance_paise >= 0)`. The service refuses an
  overdraft with `422 INSUFFICIENT_FUNDS` before the update, and the constraint catches programming
  mistakes.
- **Idempotency.** The transfer row has a unique `idempotency_key` and a SHA-256 hash of the
  canonical request. A replay returns the stored transfer and its `*_balance_after` snapshot.
  A different payload under the same key returns `409`. A concurrent duplicate is caught after the
  unique-key violation and resolved to the stored transfer, so money never moves twice.
- **No authentication.** This is a deliberate scope cut for the take-home. Account ids are trusted.

## Tests

```bash
./mvnw test
```

Windows:

```powershell
.\mvnw.cmd test
```

Nineteen tests run against a real HTTP server with an in-memory H2 database:

- `transferMovesMoneyAndUpdatesBothBalances` — the required successful transfer. Deposits 10,000
  paise, transfers 3,000, asserts `201` and balances `7000` / `3000` through the API.
- `transferIsRefusedWhenBalanceWouldGoNegative` — the required refused transfer. Deposits 1,000,
  transfers 1,500, asserts `422 INSUFFICIENT_FUNDS` and both balances unchanged.
- `repeatedIdempotencyKeyDoesNotMoveMoneyTwice` — replay returns the same transfer id, timestamp,
  and balances.
- `reusingIdempotencyKeyWithDifferentPayloadIsRejected` — `409 IDEMPOTENCY_KEY_REUSED`, no movement.
- `blankIdempotencyKeyIsRejected` — a present-but-blank key returns `400 INVALID_IDEMPOTENCY_KEY`
  and moves no money.
- `selfTransferIsRejected`, `missingAccountReturns404`, `depositMustBePositive` — edge cases.
- `fractionalTransferAmountIsRejected`, `fractionalDepositIsRejected`,
  `fractionalAccountIdIsRejected` — fractional JSON numbers return `400 INVALID_REQUEST` instead of
  being silently truncated, and balances stay unchanged.
- `unknownPathReturns404`, `wrongMethodReturns405`, `unsupportedMediaTypeReturns415` — framework-level
  client errors keep the JSON error shape and the correct 4xx status. The `405` also carries
  `Allow: POST`.
- `unsupportedAcceptOnErrorStillReturnsJson` — an XML `Accept` header cannot hide a `404`; the error
  keeps its real status and JSON body.
- `unsupportedAcceptOnSuccessReturnsNotAcceptable` — a successful response that cannot satisfy
  `Accept` returns `406 NOT_ACCEPTABLE` in JSON.
- `concurrentTransfersConserveMoney` — 50 transfers of 100 paise from A to B with 10 threads. All
  return `201`, final balances are `5000` / `5000`, and the total remains `10,000`.
- `concurrentSameKeyWithDifferentPayloadMovesMoneyOnce` — two simultaneous transfers reuse one key
  on disjoint account pairs. One returns `201`, the other `409 IDEMPOTENCY_KEY_REUSED`, and only one
  pair moves.
- `bidirectionalTransfersConserveMoneyAndDoNotDeadlock` — 50 transfers alternating A to B and B to A
  with 10 threads. All return `201`, and both balances return to `10,000`.

Last observed run:

```text
Tests run: 19, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

## Persistence

The app uses H2 file storage at `./data/wallet.mv.db`, not an in-memory store. To check it:

1. Create an account, deposit money, transfer.
2. Stop the app.
3. Start it again.
4. `GET /accounts/{id}/balance` returns the same balance.

This was verified: the app was stopped with balances `6000` / `4000`, restarted, and both balances
were still `6000` / `4000`. To reset the data, stop the app and delete `data/`.

## Status

Core complete. All three stretches complete:

- Idempotency keys on transfers — done, with replay, key-reuse, and concurrent-race tests.
- Concurrent transfers — done, in both directions, and 50 concurrent transfers conserve money.
- Restart persistence — done with the H2 file database.

Not done: authentication, idempotency for deposits (transfers are covered), a live deployment URL,
PostgreSQL, and a UI. A live URL was welcome but never required; H2 file storage on a cloud host with
an ephemeral disk would not survive a restart anyway.

## What I would change

**Add authentication and account ownership.** Right now any caller can move money from any account
by knowing its id. That is acceptable for a scoped take-home, but it would be the first thing to fix
before this was anywhere near real money.

## How this was built

Built with Codex as the coding assistant. I reviewed its output, ran the test suite and the API
commands below, and fixed the issues those checks exposed. The commits are kept in small logical
steps so the work is easy to follow.

## Verification

Environment: Windows 11, Java 21.0.2, Spring Boot 4.2.0, Maven 3.9.12 via the wrapper.

- `.\mvnw.cmd test` → `Tests run: 19, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`.
- `.\mvnw.cmd spring-boot:run` → `Started WalletApiApplication`, listening on port 8080.
- `curl.exe` against the running app, with these observed results:
  - create accounts → `201`, ids 1 and 2, balance 0
  - deposit 10,000 → `200`, `balancePaise` 10,000
  - transfer 3,000 → `201`, balances `7000` / `3000`
  - overdraft 8,000 → `422 INSUFFICIENT_FUNDS`, balances unchanged at `7000` / `3000`
  - self-transfer → `400 SAME_ACCOUNT`
  - deposit 0 → `400 VALIDATION_ERROR`
  - missing account → `404 ACCOUNT_NOT_FOUND`
  - idempotent replay of 1,000 → same `transferId`, timestamp, and balances `6000` / `4000`
  - same key, different amount → `409 IDEMPOTENCY_KEY_REUSED`
  - unknown path → `404 NOT_FOUND`
  - wrong method → `405 METHOD_NOT_ALLOWED` with `Allow: POST`
  - unsupported content type → `415 UNSUPPORTED_MEDIA_TYPE`
  - fractional transfer amount, fractional `fromAccountId`, and fractional deposit → `400 INVALID_REQUEST`,
    balances unchanged
  - blank and whitespace-only `Idempotency-Key` headers (sent with a raw HTTP client, because curl
    drops blank header values) → `400 INVALID_IDEMPOTENCY_KEY`, balances unchanged
  - `Accept: application/xml` → error path returns its real `404 ACCOUNT_NOT_FOUND` in JSON;
    success path returns `406 NOT_ACCEPTABLE` in JSON
  - 20 simultaneous bidirectional transfers → 20× `201`, balances return to `1000` / `1000`
  - replay of the durable transfer after a restart → identical body and timestamp,
    balances still `900` / `100`
- The H2 file on disk was 40,960 bytes after the run. After restart, balances were still
  `6000` / `4000`.

Because PowerShell 5.1 mangles inline JSON quotes, the Windows curl commands were run as
`curl.exe --% -s -i ... -d "{\"fromAccountId\":1,...}"`. The JSON bodies are identical to the bash
examples above; the `--%` only stops PowerShell from rewriting the quotes.
