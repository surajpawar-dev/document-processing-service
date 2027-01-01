package com.suraj.groundly.documentprocessing.properties;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "app.processing")
public class ProcessingProperties {

    @Min(1) private int corePoolSize = 2;

    @Min(1) private int maxPoolSize = 4;

    @Min(1) private int queueCapacity = 100;

    @NotBlank private String threadNamePrefix = "document-processing-";

    @NotNull private Duration keepAlive = Duration.ofSeconds(60);

    @NotNull private Duration awaitTermination = Duration.ofSeconds(30);
}
