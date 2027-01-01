package com.suraj.groundly.documentprocessing.config;

/** Names of the Resilience4j retry and circuit breaker instances in application.yml. */
public final class ResilienceNames {

    public static final String S3 = "s3";
    public static final String SQS = "sqs";

    private ResilienceNames() {}
}
