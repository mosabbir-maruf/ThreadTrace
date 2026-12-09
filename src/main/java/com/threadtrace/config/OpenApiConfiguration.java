package com.threadtrace.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

    @Bean
    OpenAPI threadTraceOpenApi(ThreadTraceProperties properties) {
        return new OpenAPI()
                .components(new Components()
                        .addSecuritySchemes(
                                "basicAuth",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("basic")
                                        .description("Demo accounts: auditor / threadtrace-demo, brand_a / threadtrace-demo, factory_a / threadtrace-demo")))
                .addSecurityItem(new SecurityRequirement().addList("basicAuth"))
                .info(new Info()
                        .title("ThreadTrace API")
                        .version("v1")
                        .description(
                                "Garment supply-chain traceability and Digital Product Passport API. Click Authorize above with `auditor` / `threadtrace-demo` (full access) or `brand_a` / `threadtrace-demo` (Brand A scope); Try it out pre-fills seeded demo IDs.")
                        .contact(new Contact().name("ThreadTrace")))
                .servers(List.of(new Server().url(properties.publicBaseUrl().toString())));
    }
}
