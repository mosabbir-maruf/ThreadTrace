package com.threadtrace.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.threadtrace.application.error.CycleDetectedException;
import com.threadtrace.application.integrity.IntegrityVerificationService;
import com.threadtrace.application.lot.LotEventApplicationService;
import com.threadtrace.application.lot.LotModels.Edge;
import com.threadtrace.application.lot.LotModels.EventResult;
import com.threadtrace.application.lot.LotModels.LotDraft;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import com.threadtrace.application.lot.TraceabilityRepository;
import com.threadtrace.application.party.PartyApplicationService;
import com.threadtrace.application.party.PartyModels.CreateFacility;
import com.threadtrace.application.party.PartyModels.CreateParty;
import com.threadtrace.application.party.PartyModels.CreateProductionLine;
import com.threadtrace.application.security.BrandScope;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class PhaseTwoIntegrationTest {
    private static final String EXTERNAL_NETWORK =
            System.getenv().getOrDefault("THREADTRACE_TESTCONTAINERS_NETWORK", "");
    private static final Network NETWORK = Network.newNetwork();

    @Container
    static final PostgreSQLContainer POSTGRES = postgresContainer();

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.datasource.url",
                () -> usesExternalNetwork()
                        ? "jdbc:postgresql://" + externalIp() + ":5432/threadtrace"
                        : POSTGRES.getJdbcUrl());
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PartyApplicationService parties;

    @Autowired
    LotEventApplicationService events;

    @Autowired
    IntegrityVerificationService integrity;

    @Autowired
    TraceabilityRepository repository;

    @Autowired
    MockMvc mvc;

    private UUID brandA;
    private UUID brandB;
    private UUID partyA;
    private UUID partyB;
    private UUID actor;

    @BeforeEach
    void seedTenancy() {
        brandA = UUID.randomUUID();
        brandB = UUID.randomUUID();
        partyA = UUID.randomUUID();
        partyB = UUID.randomUUID();
        actor = UUID.randomUUID();
        insertBrand(brandA, "A-" + brandA);
        insertBrand(brandB, "B-" + brandB);
        insertParty(partyA, "Factory A");
        insertParty(partyB, "Factory B");
        jdbc.update(
                "insert into app.brand_party_access(brand_id,party_id,relationship_code) values (?,?,'SUPPLY_CHAIN')",
                brandA,
                partyA);
        jdbc.update(
                "insert into app.brand_party_access(brand_id,party_id,relationship_code) values (?,?,'SUPPLY_CHAIN')",
                brandB,
                partyB);
        UUID userId = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.app_users
                    (id,username,password_hash,display_name,enabled,created_at,updated_at)
                select ?, 'brand-user', '{noop}unused', 'Brand User', true, now(), now()
                where not exists (select 1 from app.app_users where lower(username)='brand-user')
                """,
                userId);
        UUID actualUser = jdbc.queryForObject(
                "select id from app.app_users where username='brand-user'", UUID.class);
        jdbc.update(
                """
                insert into app.user_brand_memberships(user_id,brand_id,role_code,created_at)
                values (?,?,'BRAND_USER',now()) on conflict do nothing
                """,
                actualUser,
                brandA);
    }

    @Test
    void createsPartiesFacilitiesAndLinesWithPagination() {
        var scope = BrandScope.brand(brandA);
        var party = parties.createParty(
                scope, new CreateParty("FABRIC_MILL", "Mill Legal", "Mill", "PT", "M-1"));
        var facility = parties.createFacility(
                scope,
                new CreateFacility(
                        party.id(), "Porto Mill", "PT", "Norte", "Porto", "1 Confidential Street", 214));
        var line = parties.createProductionLine(
                scope, new CreateProductionLine(facility.id(), "LINE-01", "Cutting line"));

        assertThat(parties.listParties(scope, 0, 1).content()).hasSize(1);
        assertThat(parties.listFacilities(scope, 0, 10).content())
                .extracting("exactAddress")
                .contains("1 Confidential Street");
        assertThat(parties.listProductionLines(scope, 0, 10).content())
                .extracting("id")
                .contains(line.id());
    }

    @Test
    void recordsSplitMergeDiamondAndCompensatingCorrectionAndRejectsCycle() {
        LotDraft source = lot(partyA, "SOURCE", "100", "kg", "100", null);
        receive(brandA, source);
        LotDraft left = lot(partyA, "LEFT", "50", "kg", "50", null);
        LotDraft right = lot(partyA, "RIGHT", "50", "kg", "50", null);
        record(
                brandA,
                "CUT",
                List.of(left, right),
                List.of(
                        link(source, "INPUT"),
                        link(left, "OUTPUT"),
                        link(right, "OUTPUT")),
                List.of(edge(source, left, "50"), edge(source, right, "50")),
                null);

        LotDraft merged = lot(partyA, "MERGED", "90", "kg", "90", new BigDecimal("14.2500"));
        EventResult merge = record(
                brandA,
                "SEW",
                List.of(merged),
                List.of(link(left, "INPUT"), link(right, "INPUT"), link(merged, "OUTPUT")),
                List.of(edge(left, merged, "45"), edge(right, merged, "45")),
                null);
        EventResult correction = record(
                brandA,
                "CORRECT",
                List.of(),
                List.of(link(merged, "SUBJECT")),
                List.of(),
                merge.eventId());

        var report = integrity.verify(BrandScope.brand(brandA), merged.id());
        assertThat(report.valid()).as(report.failures().toString()).isTrue();
        assertThat(report.lotsVerified()).isEqualTo(4);
        assertThat(report.entriesVerified()).isGreaterThanOrEqualTo(7);
        assertThat(correction.chainSequences()).containsKey(merged.id());

        assertThatThrownBy(() -> record(
                        brandA,
                        "SEW",
                        List.of(),
                        List.of(link(merged, "INPUT"), link(source, "OUTPUT")),
                        List.of(edge(merged, source, "1")),
                        null))
                .isInstanceOf(CycleDetectedException.class);
    }

    @Test
    void concurrentAppendsRemainGapFreeAndDeadlockFree() throws Exception {
        LotDraft source = lot(partyA, "CONCURRENT", "20", "kg", "20", null);
        receive(brandA, source);
        int workers = 8;
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(workers);
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        for (int index = 0; index < workers; index++) {
            futures.add(executor.submit(() -> {
                start.await();
                record(
                        brandA,
                        "CORRECT",
                        List.of(),
                        List.of(link(source, "SUBJECT")),
                        List.of(),
                        null);
                return null;
            }));
        }
        start.countDown();
        for (var future : futures) {
            future.get(20, TimeUnit.SECONDS);
        }
        executor.shutdown();
        assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        var chain = repository.chain(source.id());
        assertThat(chain).hasSize(workers + 1);
        assertThat(chain).extracting(entry -> entry.sequenceNo())
                .containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L);
        var report = integrity.verify(BrandScope.brand(brandA), source.id());
        assertThat(report.valid()).as(report.failures().toString()).isTrue();
    }

    @Test
    void immutableTriggersBlockEventAndChainMutation() {
        LotDraft source = lot(partyA, "IMMUTABLE", "10", "kg", "10", null);
        EventResult received = receive(brandA, source);

        assertThatThrownBy(() -> jdbc.update(
                        "update app.lot_events set event_status='ALTERED' where id=?", received.eventId()))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "delete from app.lot_event_chain where lot_id=? and sequence_no=1", source.id()))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void verificationIdentifiesExactTamperedLotAndSequence() {
        LotDraft source = lot(partyA, "TAMPER", "10", "kg", "10", null);
        EventResult received = receive(brandA, source);
        jdbc.execute("alter table app.lot_events disable trigger lot_events_immutable");
        try {
            jdbc.update(
                    "update app.lot_events set canonical_payload='{\"tampered\":true}'::jsonb where id=?",
                    received.eventId());
        } finally {
            jdbc.execute("alter table app.lot_events enable trigger lot_events_immutable");
        }

        var report = integrity.verify(BrandScope.brand(brandA), source.id());
        assertThat(report.valid()).isFalse();
        assertThat(report.failures())
                .anySatisfy(failure -> {
                    assertThat(failure.lotId()).isEqualTo(source.id());
                    assertThat(failure.sequenceNo()).isEqualTo(1);
                    assertThat(failure.reason()).isEqualTo("HASH_MISMATCH");
                });
    }

    @Test
    void crossBrandHttpAccessIsNotFoundWhileAuditorSeesConfidentialFields() throws Exception {
        LotDraft secret =
                lot(partyB, "SECRET", "5", "pieces", "2.5", new BigDecimal("99.9900"));
        receive(brandB, secret);

        mvc.perform(get("/api/v1/lots/{id}", secret.id())
                        .with(user("brand-user").roles("BRAND"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/lots/{id}", secret.id())
                        .with(user("auditor").roles("AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unitPrice").value(99.99))
                .andExpect(jsonPath("$.currency").value("EUR"));
    }

    private EventResult receive(UUID brandId, LotDraft lot) {
        return record(
                brandId,
                "RECEIVE",
                List.of(lot),
                List.of(link(lot, "OUTPUT")),
                List.of(),
                null);
    }

    private EventResult record(
            UUID brandId,
            String eventType,
            List<LotDraft> newLots,
            List<LotLink> links,
            List<Edge> edges,
            UUID correctionOf) {
        return events.record(
                BrandScope.allBrandsAuditor(),
                actor,
                new RecordEventCommand(
                        brandId,
                        eventType,
                        eventType.equals("CORRECT") ? "RECEIVE" : eventType,
                        Instant.now(),
                        null,
                        null,
                        correctionOf,
                        newLots,
                        links,
                        edges,
                        Map.of("test", eventType)));
    }

    private LotDraft lot(
            UUID ownerParty,
            String code,
            String quantity,
            String unit,
            String mass,
            BigDecimal price) {
        return new LotDraft(
                UUID.randomUUID(),
                code + "-" + UUID.randomUUID(),
                "MATERIAL",
                ownerParty,
                null,
                new BigDecimal(quantity),
                unit,
                new BigDecimal(mass),
                unit.equals("pieces") ? new BigDecimal(quantity).intValueExact() : null,
                price,
                price == null ? null : "EUR",
                Map.of("colour", "natural"));
    }

    private LotLink link(LotDraft lot, String role) {
        return new LotLink(
                lot.id(), role, lot.quantity(), lot.unitCode(), lot.massKg(), lot.pieceCount());
    }

    private Edge edge(LotDraft parent, LotDraft child, String mass) {
        return new Edge(
                parent.id(),
                child.id(),
                new BigDecimal(mass),
                "kg",
                new BigDecimal(mass),
                child.pieceCount(),
                new BigDecimal(mass).divide(parent.massKg(), 12, java.math.RoundingMode.HALF_UP));
    }

    private void insertBrand(UUID id, String code) {
        jdbc.update(
                "insert into app.brands(id,code,legal_name,status,created_at) values (?,?,?,'ACTIVE',now())",
                id,
                code,
                code);
    }

    private void insertParty(UUID id, String name) {
        jdbc.update(
                """
                insert into app.parties
                    (id,party_type_code,legal_name,public_display_name,country_code,created_at)
                values (?,'FACTORY',?,?, 'PT', now())
                """,
                id,
                name,
                name);
    }

    private static PostgreSQLContainer postgresContainer() {
        PostgreSQLContainer container =
                new PostgreSQLContainer("postgres:17-alpine").withDatabaseName("threadtrace");
        if (usesExternalNetwork()) {
            return container.withNetworkMode(EXTERNAL_NETWORK)
                    .waitingFor(Wait.forLogMessage(
                            ".*database system is ready to accept connections.*\\n", 2));
        }
        return container.withNetwork(NETWORK);
    }

    private static boolean usesExternalNetwork() {
        return !EXTERNAL_NETWORK.isBlank();
    }

    private static String externalIp() {
        return POSTGRES.getCurrentContainerInfo()
                .getNetworkSettings()
                .getNetworks()
                .get(EXTERNAL_NETWORK)
                .getIpAddress();
    }
}
