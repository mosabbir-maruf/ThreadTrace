package com.threadtrace.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

    @Bean
    OpenAPI threadTraceOpenApi(ThreadTraceProperties properties) {
        return new OpenAPI()
                .info(new Info()
                        .title("ThreadTrace API")
                        .version("v1")
                        .description("Garment supply-chain traceability and Digital Product Passport API")
                        .contact(new Contact().name("ThreadTrace")))
                .servers(List.of(new Server().url(properties.publicBaseUrl().toString())));
    }
}
