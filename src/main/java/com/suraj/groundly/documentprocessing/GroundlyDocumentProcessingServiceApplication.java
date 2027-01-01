package com.suraj.groundly.documentprocessing;

import java.util.TimeZone;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableJpaAuditing
@EnableAsync
@EnableScheduling
public class GroundlyDocumentProcessingServiceApplication {

    private static final Logger log =
            LoggerFactory.getLogger(GroundlyDocumentProcessingServiceApplication.class);

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        log.info(
                "Starting groundly-document-processing-service timezone={}",
                TimeZone.getDefault().getID());

        SpringApplication.run(GroundlyDocumentProcessingServiceApplication.class, args);
    }
}
