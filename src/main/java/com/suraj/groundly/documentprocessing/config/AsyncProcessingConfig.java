package com.suraj.groundly.documentprocessing.config;

import com.suraj.groundly.documentprocessing.platform.concurrency.BoundedExecutors;
import com.suraj.groundly.documentprocessing.platform.concurrency.PoolSettings;
import com.suraj.groundly.documentprocessing.properties.ProcessingProperties;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * The bounded pool that processes documents. It carries the correlation id into its threads and
 * finishes running work on shutdown. When the queue is full the SQS poller runs the work itself,
 * which slows reading from the queue instead of dropping documents.
 */
@Configuration
public class AsyncProcessingConfig implements AsyncConfigurer {

    public static final String DOCUMENT_PROCESSING_EXECUTOR = "documentProcessingExecutor";

    private static final Logger log = LoggerFactory.getLogger(AsyncProcessingConfig.class);

    private final ProcessingProperties properties;

    public AsyncProcessingConfig(ProcessingProperties properties) {
        this.properties = properties;
    }

    @Bean(name = DOCUMENT_PROCESSING_EXECUTOR)
    ThreadPoolTaskExecutor documentProcessingExecutor() {
        return BoundedExecutors.create(
                properties.getThreadNamePrefix(),
                new PoolSettings(
                        properties.getCorePoolSize(),
                        properties.getMaxPoolSize(),
                        properties.getQueueCapacity(),
                        properties.getKeepAlive(),
                        properties.getAwaitTermination()));
    }

    @Override
    public Executor getAsyncExecutor() {
        return documentProcessingExecutor();
    }

    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return (ex, method, params) ->
                log.error("Background task failed method={}", method.getName(), ex);
    }
}
