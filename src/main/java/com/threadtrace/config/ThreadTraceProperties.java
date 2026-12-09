package com.threadtrace.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("threadtrace")
public record ThreadTraceProperties(
        @NotBlank String serviceName,
        @NotNull URI publicBaseUrl,
        @Valid @NotNull Storage storage,
        @Valid @NotNull Cache cache) {

    public record Storage(@NotNull Path root, @Positive long maxUploadBytes) {}

    public record Cache(@NotNull Duration publicTtl, @NotNull Duration l1Ttl) {}
}
