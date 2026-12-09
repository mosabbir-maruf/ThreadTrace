package com.threadtrace.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.http.MediaType;

import com.threadtrace.application.lot.LotEventApplicationService;
import com.threadtrace.application.lot.LotModels.Edge;
import com.threadtrace.application.lot.LotModels.LotDraft;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import com.threadtrace.application.passport.PassportApplicationService;
import com.threadtrace.application.passport.PassportModels.GeneratePassportCommand;
import com.threadtrace.application.passport.PassportSectionContributor;
import com.threadtrace.application.phase3.CertificateExpiryService;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimLedgerRow;
import com.threadtrace.application.phase3.PhaseThreeRepository;
import com.threadtrace.application.security.BrandScope;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
@Import(PhaseFourIntegrationTest.ExtensionConfiguration.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PhaseFourIntegrationTest {
    private static final String EXTERNAL_NETWORK =
            System.getenv().getOrDefault("THREADTRACE_TESTCONTAINERS_NETWORK", "");
    private static final Network NETWORK = Network.newNetwork();

    @Container
    static final PostgreSQLContainer POSTGRES = postgresContainer();

    @Container
    static final GenericContainer<?> REDIS = redisContainer();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.datasource.url",
                () -> usesExternalNetwork()
                        ? "jdbc:postgresql://" + ip(POSTGRES) + ":5432/threadtrace"
                        : POSTGRES.getJdbcUrl());
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", () -> usesExternalNetwork() ? ip(REDIS) : REDIS.getHost());
        registry.add("spring.data.redis.port", () -> usesExternalNetwork() ? 6379 : REDIS.getMappedPort(6379));
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired LotEventApplicationService lotEvents;
    @Autowired PhaseThreeRepository phaseThree;
    @Autowired PassportApplicationService passports;
    @Autowired CertificateExpiryService expiry;
    @Autowired MockMvc mvc;

    private UUID brandA;
    private UUID brandB;
    private UUID party;
    private UUID shipment;
    private UUID certificate;
    private String code;

    @BeforeEach
    void seedPassport() {
        brandA = insertBrand();
        brandB = insertBrand();
        party = insertSupplier();
        UUID facility = insertFacility(party);
        grant(brandA, party);
        insertBrandUser(brandA);
        shipment = receiveShipment(brandA, party, facility);
        certificate = phaseThree.insertCertificate(
                brandA,
                "GRS",
                "Verifier",
                "CERT-" + UUID.randomUUID(),
                LocalDate.now().minusMonths(1),
                LocalDate.now(),
                "evidence/key",
                "a".repeat(64),
                Map.of(),
                null,
                shipment);
        phaseThree.insertClaim(new ClaimLedgerRow(
                shipment,
                "RECYCLED_CONTENT",
                shipment,
                certificate,
                BigDecimal.valueOf(8),
                "kg",
                LocalDate.now(),
                1,
                true));
        code = "PASS-" + UUID.randomUUID();
        passports.generate(
                BrandScope.allBrandsAuditor(),
                UUID.randomUUID(),
                new GeneratePassportCommand(brandA, code, "STYLE-42", shipment));
    }

    @Test
    @Order(1)
    void publicSurfacesExcludeConfidentialSentinelsAndExtensionIsPublished() throws Exception {
        for (String path : List.of(
                "/",
                "/evidence",
                "/docs",
                "/p/" + code,
                "/p/" + code + ".json",
                "/p/" + code + "/qr.svg",
                "/p/" + code + "/integrity")) {
            var response = mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse();
            String raw = response.getHeaderNames() + "\n" + response.getContentAsString();
            assertThat(raw)
                    .doesNotContain("SENTINEL_EXACT_ADDR_PLOT_42")
                    .doesNotContain("999.99")
                    .doesNotContain("847991");
        }
        String json = mvc.perform(get("/p/{code}.json", code))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(json).contains("QA5_EXTENSION");

        byte[] html = mvc.perform(get("/p/{code}", code))
                .andExpect(header().string("Vary", "Accept"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        byte[] css = java.nio.file.Files.readAllBytes(
                java.nio.file.Path.of("src/main/resources/static/css/public-passport.css"));
        assertThat(html.length + css.length).isLessThan(40 * 1024);
        String htmlText = new String(html, StandardCharsets.UTF_8);
        assertThat(htmlText)
                .contains("QA5_EXTENSION")
                .contains("Verified recycled content")
                .doesNotContain("http://")
                .doesNotContain("https://");
    }

    @Test
    @Order(2)
    void brandIsHiddenCrossTenantWhileAuditorReceivesConfidentialFields() throws Exception {
        String apiCode = "API-" + UUID.randomUUID();
        mvc.perform(post("/api/v1/passports")
                        .with(user("phase4-brand-user").roles("BRAND"))
                        .header("X-Brand-Id", brandA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"brandId":"%s","passportCode":"%s","styleCode":"STYLE-API","shipmentId":"%s"}
                                """.formatted(brandA, apiCode, shipment)))
                .andExpect(status().isCreated());

        String brandList = mvc.perform(get("/api/v1/passports")
                        .with(user("phase4-brand-user").roles("BRAND"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(brandList).contains(code).contains(apiCode);

        String brandOwn = mvc.perform(get("/api/v1/passports/{code}", code)
                        .with(user("phase4-brand-user").roles("BRAND"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(brandOwn)
                .contains("INTERNAL-SUPPLIER-42")
                .doesNotContain("SENTINEL_EXACT_ADDR_PLOT_42")
                .doesNotContain("999.99")
                .doesNotContain("847991");

        mvc.perform(get("/api/v1/passports/{code}/versions", code)
                        .with(user("phase4-brand-user").roles("BRAND"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/passports/{code}", code)
                        .with(user("phase4-brand-user").roles("BRAND"))
                        .header("X-Brand-Id", brandB))
                .andExpect(status().isNotFound());
        String auditor = mvc.perform(get("/api/v1/passports/{code}", code)
                        .with(user("auditor").roles("AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(auditor)
                .contains("SENTINEL_EXACT_ADDR_PLOT_42")
                .contains("999.99")
                .contains("847991");
    }

    @Test
    @Order(3)
    void expirySweepPublishesNewVersionAndDropsCurrentClaim() throws Exception {
        expiry.scan(LocalDate.now().plusDays(1));

        String current = mvc.perform(get("/p/{code}.json", code))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=60, public, stale-while-revalidate=300"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String historical = mvc.perform(get("/p/{code}", code).param("v", "1"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=86400, public, immutable"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(current).doesNotContain("RECYCLED_CONTENT");
        assertThat(historical)
                .contains("archived")
                .contains("Version 1")
                .doesNotContain("Version 1 · current");
        assertThat(jdbc.queryForObject(
                        "select current_version from app.passports where passport_code=?",
                        Integer.class,
                        code))
                .isEqualTo(2);
    }

    @Test
    @Order(4)
    void journeyOrdersChronologicallyAndFormatsPublicHtmlCleanly() throws Exception {
        UUID facility = insertFacility(party);
        Instant start = Instant.parse("2026-11-05T09:00:00Z");
        UUID fabId = UUID.randomUUID();
        UUID cutId = UUID.randomUUID();
        UUID sewId = UUID.randomUUID();
        UUID dyeId = UUID.randomUUID();
        UUID finId = UUID.randomUUID();
        UUID packId = UUID.randomUUID();
        UUID shipId = UUID.randomUUID();

        Map<String, Object> attrs = Map.of("fibreComposition", Map.of("Recycled cotton", 80, "Organic cotton", 20));
        recordStage("RECEIVE", start, facility, fabId, null, "100", attrs);
        UUID cert = phaseThree.insertCertificate(
                brandA, "GRS", "Verifier", "GRS-CHRON-" + UUID.randomUUID(),
                LocalDate.now().minusMonths(1), LocalDate.now().plusMonths(6),
                "evidence/key", "b".repeat(64), Map.of(), null, fabId);
        phaseThree.insertClaim(new ClaimLedgerRow(
                fabId, "RECYCLED_CONTENT", fabId, cert, new BigDecimal("80"),
                "kg", LocalDate.now().plusMonths(6), 1, true));

        recordStage("CUT", start.plus(1, ChronoUnit.DAYS), facility, cutId, fabId, "94", attrs);
        recordStage("SEW", start.plus(2, ChronoUnit.DAYS), facility, sewId, cutId, "94", attrs);
        recordStage("WASH_DYE", start.plus(3, ChronoUnit.DAYS), facility, dyeId, sewId, "94", attrs);
        recordStage("FINISH", start.plus(4, ChronoUnit.DAYS), facility, finId, dyeId, "94", attrs);
        recordStage("PACK", start.plus(5, ChronoUnit.DAYS), facility, packId, finId, "94", attrs);
        recordStage("SHIP", start.plus(6, ChronoUnit.DAYS), facility, shipId, packId, "94", attrs);

        String chronCode = "CHRON-" + UUID.randomUUID();
        passports.generate(
                BrandScope.allBrandsAuditor(),
                UUID.randomUUID(),
                new GeneratePassportCommand(brandA, chronCode, "OVERSHIRT-AW26", shipId));

        String json = mvc.perform(get("/p/{code}.json", chronCode))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(json).containsSubsequence(
                "\"processStep\":\"RECEIVE\"",
                "\"processStep\":\"CUT\"",
                "\"processStep\":\"SEW\"",
                "\"processStep\":\"WASH_DYE\"",
                "\"processStep\":\"FINISH\"",
                "\"processStep\":\"PACK\"",
                "\"processStep\":\"SHIP\"");

        byte[] htmlBytes = mvc.perform(get("/p/{code}", chronCode))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        byte[] cssBytes = java.nio.file.Files.readAllBytes(
                java.nio.file.Path.of("src/main/resources/static/css/public-passport.css"));
        assertThat(htmlBytes.length + cssBytes.length).isLessThan(40 * 1024);

        String html = new String(htmlBytes, StandardCharsets.UTF_8);
        assertThat(html)
                .contains("80.0%")
                .doesNotContain("85.106383")
                .doesNotContain(shipId.toString())
                .contains("SHP-")
                .containsSubsequence(
                        "Raw Material Receipt",
                        "Cutting",
                        "Sewing",
                        "Wash &amp; Dye",
                        "Finishing",
                        "Packing",
                        "Shipment")
                .doesNotContain("http://")
                .doesNotContain("https://");
    }

    private void recordStage(
            String step, Instant at, UUID facility, UUID outId, UUID inId, String massKg, Map<String, Object> attrs) {
        BigDecimal mass = new BigDecimal(massKg);
        String inMass = step.equals("CUT") ? "100" : massKg;
        LotDraft draft = new LotDraft(
                outId, step + "-" + outId, "GARMENT", party, facility, mass, "kg", mass, 10, null, null, attrs);
        List<LotLink> links = inId == null
                ? List.of(new LotLink(outId, "OUTPUT", mass, "kg", mass, 10))
                : List.of(
                        new LotLink(inId, "INPUT", new BigDecimal(inMass), "kg", new BigDecimal(inMass), 10),
                        new LotLink(outId, "OUTPUT", mass, "kg", mass, 10));
        List<Edge> edges = inId == null
                ? List.of()
                : List.of(new Edge(inId, outId, mass, "kg", mass, 10, BigDecimal.ONE));
        lotEvents.record(
                BrandScope.allBrandsAuditor(),
                UUID.randomUUID(),
                new RecordEventCommand(brandA, step, step, at, facility, null, null, List.of(draft), links, edges, Map.of()));
    }

    @Test
    @Order(5)
    void publicCacheSurvivesRealDatabaseShutdownIncludingNotModified() throws Exception {
        var warm = mvc.perform(get("/p/{code}.json", code)).andExpect(status().isOk()).andReturn();
        String etag = warm.getResponse().getHeader("ETag");
        POSTGRES.stop();

        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/evidence")).andExpect(status().isOk());
        mvc.perform(get("/docs")).andExpect(status().isOk());
        mvc.perform(get("/p/{code}", code)).andExpect(status().isOk());
        mvc.perform(get("/p/{code}.json", code)).andExpect(status().isOk());
        mvc.perform(get("/p/{code}/qr", code)).andExpect(status().isOk());
        mvc.perform(get("/p/{code}/qr.svg", code)).andExpect(status().isOk());
        mvc.perform(get("/p/{code}/integrity", code)).andExpect(status().isOk());
        mvc.perform(get("/p/{code}.json", code).header("If-None-Match", etag))
                .andExpect(status().isNotModified());
        mvc.perform(get("/p/{code}.json", "MISSING-WHILE-DB-DOWN"))
                .andExpect(status().isServiceUnavailable());
    }

    private UUID insertBrand() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "insert into app.brands(id,code,legal_name,status,created_at) values (?,?,?,'ACTIVE',now())",
                id,
                "B-" + id,
                "Brand " + id);
        return id;
    }

    private UUID insertSupplier() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.parties
                    (id,party_type_code,legal_name,public_display_name,country_code,
                     external_identifier,created_at)
                values (?,'SPINNING_MILL','Supplier','Supplier','PT','INTERNAL-SUPPLIER-42',now())
                """,
                id);
        return id;
    }

    private UUID insertFacility(UUID partyId) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.facilities
                    (id,party_id,name,country_code,exact_address,worker_count,created_at)
                values (?,?,'Mill','PT','SENTINEL_EXACT_ADDR_PLOT_42',847991,now())
                """,
                id,
                partyId);
        return id;
    }

    private void grant(UUID brand, UUID partyId) {
        jdbc.update(
                "insert into app.brand_party_access(brand_id,party_id,relationship_code) values (?,?,'SUPPLY_CHAIN')",
                brand,
                partyId);
    }

    private UUID receiveShipment(UUID brand, UUID owner, UUID facility) {
        UUID id = UUID.randomUUID();
        LotDraft lot = new LotDraft(
                id,
                "SHIP-" + id,
                "GARMENT",
                owner,
                facility,
                BigDecimal.TEN,
                "pieces",
                BigDecimal.TEN,
                10,
                new BigDecimal("999.99"),
                "EUR",
                Map.of("fibreComposition", Map.of("Recycled cotton", 80, "Cotton", 20)));
        lotEvents.record(
                BrandScope.allBrandsAuditor(),
                UUID.randomUUID(),
                new RecordEventCommand(
                        brand,
                        "RECEIVE",
                        "RECEIVE",
                        Instant.now(),
                        facility,
                        null,
                        null,
                        List.of(lot),
                        List.of(new LotLink(id, "OUTPUT", BigDecimal.TEN, "pieces", BigDecimal.TEN, 10)),
                        List.of(),
                        Map.of()));
        return id;
    }

    private void insertBrandUser(UUID brand) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.app_users
                    (id,username,password_hash,display_name,enabled,created_at,updated_at)
                select ?,'phase4-brand-user','{noop}unused','Brand User',true,now(),now()
                where not exists(select 1 from app.app_users where username='phase4-brand-user')
                """,
                id);
        UUID actual = jdbc.queryForObject(
                "select id from app.app_users where username='phase4-brand-user'", UUID.class);
        jdbc.update(
                """
                insert into app.user_brand_memberships(user_id,brand_id,role_code,created_at)
                values (?,?,'BRAND_USER',now()) on conflict do nothing
                """,
                actual,
                brand);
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

    private static GenericContainer<?> redisContainer() {
        GenericContainer<?> container =
                new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
        return usesExternalNetwork()
                ? container.withNetworkMode(EXTERNAL_NETWORK)
                        .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1))
                : container.withNetwork(NETWORK);
    }

    private static boolean usesExternalNetwork() {
        return !EXTERNAL_NETWORK.isBlank();
    }

    private static String ip(GenericContainer<?> container) {
        return container.getCurrentContainerInfo()
                .getNetworkSettings()
                .getNetworks()
                .get(EXTERNAL_NETWORK)
                .getIpAddress();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ExtensionConfiguration {
        @Bean
        PassportSectionContributor phaseFourExtension() {
            return (source, extensions) -> extensions.put("newPhase4Field", "QA5_EXTENSION");
        }
    }
}
