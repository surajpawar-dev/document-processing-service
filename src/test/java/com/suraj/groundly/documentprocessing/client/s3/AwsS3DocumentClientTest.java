package com.suraj.groundly.documentprocessing.client.s3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import com.suraj.groundly.documentprocessing.exception.StorageException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

class AwsS3DocumentClientTest {

    private final S3Client s3 = mock(S3Client.class);

    private static RetryRegistry retries() {
        return RetryRegistry.of(
                RetryConfig.custom()
                        .maxAttempts(3)
                        .waitDuration(Duration.ofMillis(1))
                        .retryExceptions(SdkClientException.class)
                        .build());
    }

    private AwsS3DocumentClient client(CircuitBreakerRegistry breakers) {
        return new AwsS3DocumentClient(s3, retries(), breakers);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aNetworkFailureIsRetried() {
        ResponseInputStream<?> stream = mock(ResponseInputStream.class);
        when(s3.getObject(any(GetObjectRequest.class)))
                .thenThrow(SdkClientException.create("reset"))
                .thenReturn((ResponseInputStream) stream);

        assertThat(client(CircuitBreakerRegistry.ofDefaults()).readObject("b", "k"))
                .isSameAs(stream);
        verify(s3, times(2)).getObject(any(GetObjectRequest.class));
    }

    @Test
    void aMissingFileFailsAtOnce() {
        when(s3.getObject(any(GetObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().message("missing").build());
        AwsS3DocumentClient client = client(CircuitBreakerRegistry.ofDefaults());

        assertThatThrownBy(() -> client.readObject("b", "k"))
                .isInstanceOf(DocumentReadException.class)
                .hasMessage("Unable to read document from S3");
        verify(s3, times(1)).getObject(any(GetObjectRequest.class));
    }

    @Test
    void anOpenCircuitFailsFastWithoutCallingS3() {
        CircuitBreakerRegistry breakers =
                CircuitBreakerRegistry.of(CircuitBreakerConfig.ofDefaults());
        AwsS3DocumentClient client = client(breakers);
        breakers.circuitBreaker("s3").transitionToOpenState();

        assertThatThrownBy(() -> client.readObject("b", "k"))
                .isInstanceOf(DocumentReadException.class)
                .hasMessageContaining("circuit breaker is open");
        verify(s3, times(0)).getObject(any(GetObjectRequest.class));
    }

    @Test
    void aDeleteIsRetriedAfterANetworkFailure() {
        when(s3.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(SdkClientException.create("reset"))
                .thenReturn(null);

        client(CircuitBreakerRegistry.ofDefaults()).deleteObject("b", "k");

        verify(s3, times(2)).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    void aFailedDeleteIsAStorageError() {
        when(s3.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().message("no").build());
        AwsS3DocumentClient client = client(CircuitBreakerRegistry.ofDefaults());

        assertThatThrownBy(() -> client.deleteObject("b", "k"))
                .isInstanceOf(StorageException.class);
    }

    @Test
    void anOpenCircuitStopsADelete() {
        CircuitBreakerRegistry breakers = CircuitBreakerRegistry.ofDefaults();
        AwsS3DocumentClient client = client(breakers);
        breakers.circuitBreaker("s3").transitionToOpenState();

        assertThatThrownBy(() -> client.deleteObject("b", "k"))
                .isInstanceOf(StorageException.class)
                .hasMessageContaining("circuit breaker is open");
    }
}
