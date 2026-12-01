package com.stakflow.service;

import com.stakflow.exception.BusinessConflictException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class IdempotencySupport {

    private final TransactionTemplate writeTemplate;
    private final TransactionTemplate readTemplate;

    public IdempotencySupport(PlatformTransactionManager transactionManager) {
        this.writeTemplate = new TransactionTemplate(transactionManager);
        this.readTemplate = new TransactionTemplate(transactionManager);
        this.readTemplate.setReadOnly(true);
    }

    public String resolveKey(String headerKey, String bodyKey) {
        String chosen = (headerKey != null && !headerKey.isBlank()) ? headerKey : bodyKey;
        if (chosen == null || chosen.isBlank()) {
            return null;
        }
        return chosen.trim();
    }

    public String sha256(String canonicalPayload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonicalPayload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public <R> R execute(
            String idempotencyKey,
            String requestHash,
            Function<String, Optional<ExistingIdempotentRecord<R>>> lookupExisting,
            Supplier<R> createOperation
    ) {
        if (idempotencyKey == null) {
            return writeTemplate.execute(status -> createOperation.get());
        }

        Optional<ExistingIdempotentRecord<R>> preExisting = readTemplate.execute(status -> lookupExisting.apply(idempotencyKey));
        if (preExisting != null && preExisting.isPresent()) {
            return validateAndReturn(preExisting.get(), requestHash);
        }

        try {
            return writeTemplate.execute(status -> createOperation.get());
        } catch (DataIntegrityViolationException ex) {
            Optional<ExistingIdempotentRecord<R>> concurrentExisting =
                    readTemplate.execute(status -> lookupExisting.apply(idempotencyKey));
            if (concurrentExisting != null && concurrentExisting.isPresent()) {
                return validateAndReturn(concurrentExisting.get(), requestHash);
            }
            throw ex;
        }
    }

    private <R> R validateAndReturn(ExistingIdempotentRecord<R> existing, String incomingHash) {
        if (existing.requestHash() != null && !existing.requestHash().equals(incomingHash)) {
            throw new BusinessConflictException("Idempotency key has already been used with a different request payload");
        }
        return existing.response();
    }

    public record ExistingIdempotentRecord<R>(String requestHash, R response) {
    }
}
