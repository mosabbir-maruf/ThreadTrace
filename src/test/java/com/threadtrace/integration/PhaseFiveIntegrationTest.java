package com.threadtrace.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.threadtrace.application.integrity.IntegrityVerificationService;
import com.threadtrace.application.lot.LotEventApplicationService;
import com.threadtrace.application.lot.LotModels.LotDraft;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimLedgerRow;
import com.threadtrace.application.phase3.PhaseThreeRepository;
import com.threadtrace.application.security.BrandScope;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class PhaseFiveIntegrationTest {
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
    @Autowired IntegrityVerificationService integrity;
    @Autowired ObjectMapper objectMapper;
    @Autowired MockMvc mvc;

    private UUID brandA;
    private UUID brandB;
    private UUID partyA;
    private UUID facilityA;
    private String fabricCodeA;
    private UUID fabricLotA;
    private String fabricCodeB;
    private UUID fabricLotB;
    private String brandAUser;
    private String factoryAUser;
    private String brandBUser;

    @BeforeEach
    void seed() {
        brandA = insertBrand();
        brandB = insertBrand();
        partyA = insertParty("FABRIC_MILL");
        UUID partyB = insertParty("FABRIC_MILL");
        facilityA = insertFacility(partyA, "Factory-A");
        UUID facilityB = insertFacility(partyB, "Factory-B");
        grant(brandA, partyA);
        grant(brandB, partyB);
        brandAUser = "phase5-brand-a-" + shortId();
        factoryAUser = "phase5-factory-a-" + shortId();
        brandBUser = "phase5-brand-b-" + shortId();
        insertUser(brandAUser, brandA, "BRAND_USER");
        insertUser(factoryAUser, brandA, "FACTORY_USER");
        insertUser(brandBUser, brandB, "BRAND_USER");

        fabricCodeA = "FAB-A-" + shortId();
        fabricLotA = receiveFabric(brandA, partyA, facilityA, fabricCodeA);
        fabricCodeB = "FAB-B-" + shortId();
        fabricLotB = receiveFabric(brandB, partyB, facilityB, fabricCodeB);
    }

    @Test
    void cuttingCsvBatchImportCommitsValidRowsRejectsInvalidRowsAndProducesFormulaSafeCsv() throws Exception {
        String bundleOk = "BND-OK-" + shortId();
        String csv = """
                source_lot_code,target_lot_code,input_mass_kg,output_mass_kg,piece_count,occurred_at
                %s,%s,10,9.5,20,2026-12-01T08:00:00Z
                =cmd|bad,BND-INJ,-5,8,10,bad-date
                UNKNOWN-LOT,BND-NO-SRC,10,9.5,10,2026-12-01T09:00:00Z
                %s,BND-CROSS,10,9.5,10,2026-12-01T09:00:00Z
                %s,BND-LOSS,10,8.0,10,2026-12-01T09:00:00Z
                """.formatted(fabricCodeA, bundleOk, fabricCodeB, fabricCodeA);

        MockMultipartFile file = new MockMultipartFile(
                "file", "cutting-report.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        String response = mvc.perform(multipart("/api/v1/imports")
                        .file(file)
                        .param("sourceType", "CUTTING_CSV")
                        .with(user(factoryAUser).roles("FACTORY"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode jobJson = objectMapper.readTree(response);
        UUID jobId = UUID.fromString(jobJson.get("id").asText());
        assertThat(jobJson.get("status").asText()).isEqualTo("PARTIAL");
        assertThat(jobJson.get("totalRows").asInt()).isEqualTo(5);
        assertThat(jobJson.get("acceptedRows").asInt()).isEqualTo(1);
        assertThat(jobJson.get("rejectedRows").asInt()).isEqualTo(4);

        UUID committedLotId = jdbc.queryForObject(
                "select id from app.lots where brand_id=? and lot_code=?",
                UUID.class,
                brandA,
                bundleOk);
        assertThat(integrity.verify(BrandScope.brand(brandA), committedLotId).valid()).isTrue();

        String detailJson = mvc.perform(get("/api/v1/imports/{jobId}", jobId)
                        .with(user(factoryAUser).roles("FACTORY"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(detailJson)
                .contains("INVALID_QUANTITY")
                .contains("INVALID_TIMESTAMP")
                .contains("UNKNOWN_OR_UNAUTHORIZED_LOT")
                .contains("EXCESS_PROCESS_LOSS");

        mvc.perform(get("/api/v1/imports/{jobId}", jobId)
                        .with(user(brandBUser).roles("BRAND"))
                        .header("X-Brand-Id", brandB))
                .andExpect(status().isNotFound());

        String rejectionCsv = mvc.perform(get("/api/v1/imports/{jobId}/rejections.csv", jobId)
                        .with(user(factoryAUser).roles("FACTORY"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(rejectionCsv)
                .contains("'=cmd|bad")
                .contains("'-5")
                .contains("EXCESS_PROCESS_LOSS");

        Integer auditCount = jdbc.queryForObject(
                "select count(*) from app.audit_records where target_id=? and action_code='BULK_IMPORT_SUBMITTED'",
                Integer.class,
                jobId.toString());
        assertThat(auditCount).isEqualTo(1);
    }

    @Test
    void packingListExcelBatchImportMergesLotsAndCreatesShipments() throws Exception {
        String bundle1 = "BND-P1-" + shortId();
        String bundle2 = "BND-P2-" + shortId();
        cutBundle(brandA, partyA, facilityA, fabricLotA, bundle1, new BigDecimal("5.0"), 10);
        cutBundle(brandA, partyA, facilityA, fabricLotA, bundle2, new BigDecimal("5.0"), 10);

        String cartonOk = "CTN-OK-" + shortId();
        String shipCode = "SHP-" + shortId();
        byte[] xlsx = packingWorkbook(List.of(
                List.of("PACK", bundle1 + "," + bundle2, cartonOk, 20, 10.0, shipCode, "2026-12-02T10:00:00Z"),
                List.of("SHIP", "MISSING-CTN", "SHP-BAD-" + shortId(), 10, 5.0, "", "bad-date")));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "packing-list.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                xlsx);

        String response = mvc.perform(multipart("/api/v1/imports")
                        .file(file)
                        .param("sourceType", "PACKING_XLSX")
                        .with(user(factoryAUser).roles("FACTORY"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode jobJson = objectMapper.readTree(response);
        assertThat(jobJson.get("status").asText()).isEqualTo("PARTIAL");
        assertThat(jobJson.get("acceptedRows").asInt()).isEqualTo(1);
        assertThat(jobJson.get("rejectedRows").asInt()).isEqualTo(1);

        UUID cartonLotId = jdbc.queryForObject(
                "select id from app.lots where brand_id=? and lot_code=?",
                UUID.class,
                brandA,
                cartonOk);
        assertThat(integrity.verify(BrandScope.brand(brandA), cartonLotId).valid()).isTrue();
        Integer shipmentCount = jdbc.queryForObject(
                "select count(*) from app.shipment_lots sl join app.shipments s on s.id=sl.shipment_id where s.brand_id=? and s.shipment_code=? and sl.lot_id=?",
                Integer.class,
                brandA,
                shipCode,
                cartonLotId);
        assertThat(shipmentCount).isEqualTo(1);

        String jobsPage = mvc.perform(get("/api/v1/imports")
                        .with(user(factoryAUser).roles("FACTORY"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(jobsPage).contains("packing-list.xlsx");
    }

    @Test
    void portalPagesEnforceRoleGuardsBrandIsolationAndCsrf() throws Exception {
        String bundle = "BND-PORTAL-" + shortId();
        UUID bundleId = cutBundle(brandA, partyA, facilityA, fabricLotA, bundle, new BigDecimal("9.5"), 20);
        UUID certId = phaseThree.insertCertificate(
                brandA,
                "GRS",
                "Verifier",
                "CERT-P5-" + shortId(),
                LocalDate.now().minusDays(10),
                LocalDate.now().plusDays(5),
                "evidence/cert",
                "b".repeat(64),
                Map.of(),
                null,
                bundleId);
        phaseThree.insertClaim(new ClaimLedgerRow(
                bundleId, "RECYCLED_CONTENT", bundleId, certId, BigDecimal.ONE, "kg", LocalDate.now().plusDays(5), 1, true));
        phaseThree.addFinding(brandA, bundleId, null, "OVERCLAIMED_CONTENT", "HIGH", Map.of("test", true));

        // Brand Trace Explorer: 200 OK with SVG DAG + accessible path list; 404 on Brand B lot
        String loginHtml = mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(loginHtml)
                .doesNotContain("sign out")
                .doesNotContain("/auditor/integrity")
                .doesNotContain("portal-subnav");

        String lotsHtml = mvc.perform(get("/brand/lots")
                        .with(user(brandAUser).roles("BRAND")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(lotsHtml)
                .contains(bundle)
                .contains("sign out")
                .doesNotContain("/auditor/integrity");

        String traceHtml = mvc.perform(get("/brand/trace")
                        .param("lotId", bundleId.toString())
                        .param("direction", "backward")
                        .param("depth", "6")
                        .with(user(brandAUser).roles("BRAND")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(traceHtml)
                .contains("<svg")
                .contains("<title>")
                .contains("trace-paths")
                .contains(fabricCodeA)
                .contains(bundle);

        mvc.perform(get("/brand/trace")
                        .param("lotId", fabricLotB.toString())
                        .with(user(brandAUser).roles("BRAND")))
                .andExpect(status().isNotFound());

        // Auditor pages: 403 for Brand, 200 OK for Auditor
        mvc.perform(get("/auditor/integrity").with(user(brandAUser).roles("BRAND")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/auditor/findings").with(user(brandAUser).roles("BRAND")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/auditor/evidence").with(user(brandAUser).roles("BRAND")))
                .andExpect(status().isForbidden());

        String integrityHtml = mvc.perform(get("/auditor/integrity")
                        .param("query", bundleId.toString())
                        .with(user("auditor").roles("AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(integrityHtml).contains("VERIFIED").contains(bundle).contains("sign out").contains("/auditor/integrity");

        String findingsHtml = mvc.perform(get("/auditor/findings")
                        .param("type", "OVERCLAIMED_CONTENT")
                        .with(user("auditor").roles("AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(findingsHtml).contains("OVERCLAIMED_CONTENT");

        String evidenceHtml = mvc.perform(get("/auditor/evidence")
                        .with(user("auditor").roles("AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(evidenceHtml).contains("Due 0–7 days").contains("Run Expiry Sweep");

        mvc.perform(post("/auditor/evidence/expiry-sweep")
                        .with(user("auditor").roles("AUDITOR")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/auditor/evidence/expiry-sweep")
                        .with(user("auditor").roles("AUDITOR"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        // Factory Portal Bulk Import UI + CSRF enforcement
        mvc.perform(get("/factory/imports").with(user(factoryAUser).roles("FACTORY")))
                .andExpect(status().isOk());

        String portalBundle = "BND-UI-" + shortId();
        String csv = """
                source_lot_code,target_lot_code,input_mass_kg,output_mass_kg,piece_count
                %s,%s,10,9.5,20
                """.formatted(fabricCodeA, portalBundle);
        MockMultipartFile upload = new MockMultipartFile(
                "file", "portal-cut.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        // Missing CSRF token must be rejected with 403
        mvc.perform(multipart("/factory/imports")
                        .file(upload)
                        .param("sourceType", "CUTTING_CSV")
                        .with(user(factoryAUser).roles("FACTORY")))
                .andExpect(status().isForbidden());

        String redirectLocation = mvc.perform(multipart("/factory/imports")
                        .file(upload)
                        .param("sourceType", "CUTTING_CSV")
                        .with(user(factoryAUser).roles("FACTORY"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/factory/imports/*"))
                .andReturn()
                .getResponse()
                .getRedirectedUrl();

        String detailHtml = mvc.perform(get(redirectLocation)
                        .with(user(factoryAUser).roles("FACTORY")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(detailHtml).contains("COMPLETED").contains("portal-cut.csv");
    }

    private byte[] packingWorkbook(List<List<Object>> rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Packing");
            List<String> headers = List.of(
                    "event_type", "source_lot_codes", "target_lot_code", "piece_count", "mass_kg", "shipment_code", "occurred_at");
            Row header = sheet.createRow(0);
            for (int c = 0; c < headers.size(); c++) {
                header.createCell(c).setCellValue(headers.get(c));
            }
            for (int r = 0; r < rows.size(); r++) {
                Row row = sheet.createRow(r + 1);
                List<Object> values = rows.get(r);
                for (int c = 0; c < values.size(); c++) {
                    Object value = values.get(c);
                    if (value instanceof Number num) {
                        row.createCell(c).setCellValue(num.doubleValue());
                    } else if (value != null) {
                        row.createCell(c).setCellValue(value.toString());
                    }
                }
            }
            wb.write(out);
            return out.toByteArray();
        }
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

    private UUID insertParty(String type) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.parties
                    (id,party_type_code,legal_name,public_display_name,country_code,created_at)
                values (?, ?, 'Mill Legal', 'Mill', 'PT', now())
                """,
                id,
                type);
        return id;
    }

    private UUID insertFacility(UUID partyId, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.facilities
                    (id,party_id,name,country_code,created_at)
                values (?, ?, ?, 'PT', now())
                """,
                id,
                partyId,
                name);
        return id;
    }

    private void grant(UUID brand, UUID party) {
        jdbc.update(
                "insert into app.brand_party_access(brand_id,party_id,relationship_code) values (?,?,'SUPPLY_CHAIN')",
                brand,
                party);
    }

    private void insertUser(String username, UUID brand, String roleCode) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.app_users
                    (id,username,password_hash,display_name,enabled,created_at,updated_at)
                select ?,?,'{noop}unused',?,true,now(),now()
                where not exists (select 1 from app.app_users where lower(username)=lower(?))
                """,
                id,
                username,
                username,
                username);
        UUID actual = jdbc.queryForObject(
                "select id from app.app_users where lower(username)=lower(?)", UUID.class, username);
        jdbc.update(
                """
                insert into app.user_brand_memberships(user_id,brand_id,role_code,created_at)
                values (?,?,?,now()) on conflict do nothing
                """,
                actual,
                brand,
                roleCode);
    }

    private UUID receiveFabric(UUID brand, UUID party, UUID facility, String lotCode) {
        UUID id = UUID.randomUUID();
        LotDraft draft = new LotDraft(
                id,
                lotCode,
                "FABRIC",
                party,
                facility,
                new BigDecimal("100"),
                "kg",
                new BigDecimal("100"),
                null,
                null,
                null,
                Map.of("fibreComposition", Map.of("Cotton", 100)));
        lotEvents.record(
                BrandScope.brand(brand),
                UUID.randomUUID(),
                new RecordEventCommand(
                        brand,
                        "RECEIVE",
                        "RECEIVE",
                        Instant.now(),
                        facility,
                        null,
                        null,
                        List.of(draft),
                        List.of(new LotLink(id, "OUTPUT", new BigDecimal("100"), "kg", new BigDecimal("100"), null)),
                        List.of(),
                        Map.of()));
        return id;
    }

    private UUID cutBundle(
            UUID brand, UUID party, UUID facility, UUID sourceLotId, String targetCode, BigDecimal massKg, int pieces) {
        UUID id = UUID.randomUUID();
        LotDraft draft = new LotDraft(
                id,
                targetCode,
                "CUT_BUNDLE",
                party,
                facility,
                BigDecimal.valueOf(pieces),
                "pieces",
                massKg,
                pieces,
                null,
                null,
                Map.of("fibreComposition", Map.of("Cotton", 100)));
        lotEvents.record(
                BrandScope.brand(brand),
                UUID.randomUUID(),
                new RecordEventCommand(
                        brand,
                        "CUT",
                        "CUT",
                        Instant.now(),
                        facility,
                        null,
                        null,
                        List.of(draft),
                        List.of(
                                new LotLink(sourceLotId, "INPUT", massKg.multiply(new BigDecimal("1.05")), "kg", massKg.multiply(new BigDecimal("1.05")), null),
                                new LotLink(id, "OUTPUT", BigDecimal.valueOf(pieces), "pieces", massKg, pieces)),
                        List.of(new com.threadtrace.application.lot.LotModels.Edge(
                                sourceLotId, id, massKg, "kg", massKg, pieces, BigDecimal.ONE)),
                        Map.of()));
        return id;
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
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
}
