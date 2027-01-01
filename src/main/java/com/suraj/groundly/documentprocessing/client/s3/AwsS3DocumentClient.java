package com.suraj.groundly.documentprocessing.client.s3;

import com.suraj.groundly.documentprocessing.config.ResilienceNames;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import com.suraj.groundly.documentprocessing.exception.StorageException;
import com.suraj.groundly.documentprocessing.platform.aop.Monitored;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import java.io.InputStream;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

/**
 * Reads source documents from S3. Network failures are retried, and repeated failures open a
 * circuit breaker so processing fails fast while S3 is unreachable.
 */
@Component
@Monitored
public class AwsS3DocumentClient implements S3DocumentClient {

    private static final Logger log = LoggerFactory.getLogger(AwsS3DocumentClient.class);

    private final S3Client s3Client;
    private final Retry retry;
    private final CircuitBreaker circuitBreaker;

    public AwsS3DocumentClient(
            S3Client s3Client,
            RetryRegistry retryRegistry,
            CircuitBreakerRegistry circuitBreakerRegistry) {
        this.s3Client = s3Client;
        this.retry = retryRegistry.retry(ResilienceNames.S3);
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(ResilienceNames.S3);
    }

    @Override
    public InputStream readObject(String bucket, String key) {
        log.info("Reading document from S3 bucket={} key={}", bucket, key);
        Supplier<InputStream> read =
                () ->
                        s3Client.getObject(
                                GetObjectRequest.builder().bucket(bucket).key(key).build());
        try {
            return Retry.decorateSupplier(
                            retry, CircuitBreaker.decorateSupplier(circuitBreaker, read))
                    .get();
        } catch (CallNotPermittedException ex) {
            throw new DocumentReadException("S3 is unavailable, its circuit breaker is open", ex);
        } catch (RuntimeException ex) {
            throw new DocumentReadException("Unable to read document from S3", ex);
        }
    }

    @Override
    public void deleteObject(String bucket, String key) {
        log.info("Deleting document from S3 bucket={} key={}", bucket, key);
        Runnable delete =
                () ->
                        s3Client.deleteObject(
                                DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        try {
            Retry.decorateRunnable(retry, CircuitBreaker.decorateRunnable(circuitBreaker, delete))
                    .run();
        } catch (CallNotPermittedException ex) {
            throw new StorageException("S3 is unavailable, its circuit breaker is open", ex);
        } catch (RuntimeException ex) {
            throw new StorageException("Unable to delete document from S3", ex);
        }
    }
}
