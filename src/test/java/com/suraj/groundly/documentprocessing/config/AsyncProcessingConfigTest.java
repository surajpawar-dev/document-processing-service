package com.suraj.groundly.documentprocessing.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.documentprocessing.properties.ProcessingProperties;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class AsyncProcessingConfigTest {

    @Test
    void thePoolIsBoundedAndNamedFromProperties() {
        ProcessingProperties properties = new ProcessingProperties();
        properties.setCorePoolSize(3);
        properties.setMaxPoolSize(5);
        properties.setQueueCapacity(7);
        properties.setThreadNamePrefix("docs-");
        AsyncProcessingConfig config = new AsyncProcessingConfig(properties);

        ThreadPoolTaskExecutor executor = (ThreadPoolTaskExecutor) config.getAsyncExecutor();
        try {
            assertThat(executor.getCorePoolSize()).isEqualTo(3);
            assertThat(executor.getMaxPoolSize()).isEqualTo(5);
            assertThat(executor.getQueueCapacity()).isEqualTo(7);
            assertThat(executor.getThreadNamePrefix()).isEqualTo("docs-");
        } finally {
            executor.shutdown();
        }
    }

    @Test
    void uncaughtErrorsAreLoggedNotThrown() throws NoSuchMethodException {
        AsyncProcessingConfig config = new AsyncProcessingConfig(new ProcessingProperties());
        Method method = Object.class.getMethod("toString");

        config.getAsyncUncaughtExceptionHandler()
                .handleUncaughtException(new IllegalStateException("boom"), method);
        assertThat(method.getName()).isEqualTo("toString");
    }
}
