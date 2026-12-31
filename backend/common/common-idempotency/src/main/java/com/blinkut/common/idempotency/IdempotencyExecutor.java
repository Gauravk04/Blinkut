package com.blinkut.common.idempotency;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs an action once per (scope, key) and replays its response afterwards.
 *
 * <p>The key row and the action share one transaction. A second request with the same key waits on
 * the key's unique index until the first commits, then reads its response. If the action fails,
 * the key is rolled back and the client may retry. The action must only write to the database:
 * remote calls belong after the commit.
 */
public class IdempotencyExecutor {
    private record Stored(byte[] requestHash, String response) {}

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final TransactionTemplate transaction;

    public IdempotencyExecutor(JdbcClient jdbc, JsonMapper json, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.json = json;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * The response of an earlier request with this key, if there was one. Use it to skip work that
     * must happen before {@link #execute}, such as remote calls.
     */
    public <R> Optional<R> find(String scope, String key, Object request, Class<R> responseType) {
        return lookup(scope, key).map(stored -> read(stored, hash(request), responseType));
    }

    public <R> R execute(String scope, String key, Object request, Class<R> responseType, Supplier<R> action) {
        byte[] hash = hash(request);
        return transaction.execute(status -> {
            int claimed = jdbc.sql("""
                            INSERT INTO idempotency_key (scope, idem_key, request_hash)
                            VALUES (:scope, :key, :hash) ON CONFLICT DO NOTHING""")
                    .param("scope", scope)
                    .param("key", key)
                    .param("hash", hash)
                    .update();
            if (claimed == 0) {
                return read(lookup(scope, key).orElseThrow(), hash, responseType);
            }
            R response = action.get();
            jdbc.sql("""
                            UPDATE idempotency_key SET response = CAST(:response AS jsonb)
                             WHERE scope = :scope AND idem_key = :key""")
                    .param("response", json.writeValueAsString(response))
                    .param("scope", scope)
                    .param("key", key)
                    .update();
            return response;
        });
    }

    private Optional<Stored> lookup(String scope, String key) {
        return jdbc.sql("""
                        SELECT request_hash, response::text AS response FROM idempotency_key
                         WHERE scope = :scope AND idem_key = :key""")
                .param("scope", scope)
                .param("key", key)
                .query((rs, row) -> new Stored(rs.getBytes("request_hash"), rs.getString("response")))
                .optional();
    }

    private <R> R read(Stored stored, byte[] hash, Class<R> responseType) {
        if (!MessageDigest.isEqual(stored.requestHash(), hash)) {
            throw new ApiException(ErrorCode.IDEMPOTENCY_MISMATCH);
        }
        return json.readValue(stored.response(), responseType);
    }

    private byte[] hash(Object request) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(request));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
