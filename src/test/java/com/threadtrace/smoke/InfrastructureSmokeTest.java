package com.threadtrace.smoke;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class InfrastructureSmokeTest {

    private static final String EXTERNAL_NETWORK =
            System.getenv().getOrDefault("THREADTRACE_TESTCONTAINERS_NETWORK", "");
    private static final Network NETWORK = Network.newNetwork();

    @Container
    static final PostgreSQLContainer POSTGRES = postgresContainer();

    @Container
    static final GenericContainer<?> REDIS = redisContainer();

    @DynamicPropertySource
    static void infrastructureProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.datasource.url",
                () -> usesExternalNetwork()
                        ? "jdbc:postgresql://" + externalIp(POSTGRES) + ":5432/threadtrace"
                        : POSTGRES.getJdbcUrl());
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", () -> usesExternalNetwork() ? externalIp(REDIS) : REDIS.getHost());
        registry.add("spring.data.redis.port", () -> usesExternalNetwork() ? 6379 : REDIS.getMappedPort(6379));
    }

    @Autowired
    DataSource dataSource;

    @Autowired
    StringRedisTemplate redis;

    @Test
    void migrationsAndInfrastructureAreUsable() throws Exception {
        try (var connection = dataSource.getConnection();
                var statement = connection.prepareStatement(
                        """
                        select count(*)
                        from information_schema.tables
                        where (table_schema = 'app' and table_name = 'app_users')
                           or (table_schema = 'batch' and table_name = 'batch_job_instance')
                        """);
                var result = statement.executeQuery()) {
            assertThat(result.next()).isTrue();
            assertThat(result.getInt(1)).isEqualTo(2);
        }

        redis.opsForValue().set("threadtrace:smoke", "ready");
        assertThat(redis.opsForValue().get("threadtrace:smoke")).isEqualTo("ready");
    }

    private static PostgreSQLContainer postgresContainer() {
        PostgreSQLContainer container =
                new PostgreSQLContainer("postgres:17-alpine").withDatabaseName("threadtrace");
        if (usesExternalNetwork()) {
            return container.withNetworkMode(EXTERNAL_NETWORK)
                    .withNetworkAliases("postgres")
                    .waitingFor(Wait.forLogMessage(
                            ".*database system is ready to accept connections.*\\n", 2));
        }
        return container.withNetwork(NETWORK);
    }

    private static GenericContainer<?> redisContainer() {
        GenericContainer<?> container = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"));
        if (usesExternalNetwork()) {
            return container.withNetworkMode(EXTERNAL_NETWORK)
                    .withNetworkAliases("redis")
                    .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1));
        }
        return container.withExposedPorts(6379).withNetwork(NETWORK);
    }

    private static boolean usesExternalNetwork() {
        return !EXTERNAL_NETWORK.isBlank();
    }

    private static String externalIp(GenericContainer<?> container) {
        return container.getCurrentContainerInfo()
                .getNetworkSettings()
                .getNetworks()
                .get(EXTERNAL_NETWORK)
                .getIpAddress();
    }
}
