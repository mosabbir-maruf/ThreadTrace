package com.threadtrace.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.threadtrace.application.lot.LotEventApplicationService;
import com.threadtrace.application.lot.LotModels.Edge;
import com.threadtrace.application.lot.LotModels.LotDraft;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import com.threadtrace.application.phase3.CertificateExpiryService;
import com.threadtrace.application.phase3.ConfigurationAdminService;
import com.threadtrace.application.phase3.LineageQueryService;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimLedgerRow;
import com.threadtrace.application.phase3.PhaseThreeModels.EmissionFactor;
import com.threadtrace.application.phase3.PhaseThreeModels.ProcessRule;
import com.threadtrace.application.phase3.PhaseThreeRepository;
import com.threadtrace.application.security.BrandScope;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
class PhaseThreeIntegrationTest {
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

    @Autowired JdbcTemplate jdbc;
    @Autowired LotEventApplicationService events;
    @Autowired PhaseThreeRepository phaseThree;
    @Autowired LineageQueryService lineage;
    @Autowired CertificateExpiryService expiry;
    @Autowired ConfigurationAdminService configuration;
    @Autowired MockMvc mvc;

    private UUID brandA;
    private UUID brandB;
    private UUID sourceParty;
    private UUID actor;

    @BeforeEach
    void seed() {
        brandA = insertBrand();
        brandB = insertBrand();
        sourceParty = insertParty("SPINNING_MILL");
        actor = UUID.randomUUID();
        grant(brandA, sourceParty);
        insertBrandUser(brandA);
    }

    @Test
    void qa2SchemaRejectsAmbiguousScopesDuplicateScopesAndNullRegionFactorDuplicates() {
        LotDraft lot = lot(sourceParty, "SCHEMA", "10");
        receive(brandA, lot);
        UUID certificate = certificate(brandA, lot.id(), LocalDate.now().plusDays(10));

        assertThatThrownBy(() -> jdbc.update(
                        """
                        insert into app.certificate_scopes(id,certificate_id,party_id,lot_id)
                        values (?,?,?,?)
                        """,
                        UUID.randomUUID(),
                        certificate,
                        sourceParty,
                        lot.id()))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "insert into app.certificate_scopes(id,certificate_id,lot_id) values (?,?,?)",
                        UUID.randomUUID(),
                        certificate,
                        lot.id()))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                        """
                        insert into app.config_emission_factors
                            (id,process_step_code,factor_code,impact_type_code,value,numerator_unit,
                             denominator_unit,valid_from,region_code)
                        values (?,'CUT','CUT_WATER','WATER',1,'L','kg','2025-01-01',null)
                        """,
                        UUID.randomUUID()))
                .isInstanceOf(DataAccessException.class);

        assertThat(jdbc.queryForObject(
                        """
                        select count(*) from pg_indexes
                        where schemaname='app' and indexname in ('uq_cert_scope_party','uq_cert_scope_lot')
                        """,
                        Integer.class))
                .isEqualTo(2);
    }

    @Test
    void qa5AddsNewConfigurationWithoutCodeChanges() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        String step = "LASER_" + suffix;
        configuration.createProcessStep(step, "Laser treatment", 75);
        configuration.createClaimType("CLAIM_" + suffix, "Custom claim", "Verified custom claim");
        configuration.createCertificateType(
                "CERT_" + suffix, "Custom certificate", List.of("CLAIM_" + suffix));
        UUID factor = configuration.createFactor(
                new EmissionFactor(
                        null, step, "FACTOR_" + suffix, "ENERGY", new BigDecimal("2.5"), "MJ", "kg", null),
                LocalDate.now().minusDays(1));
        UUID rule = configuration.createRule(
                new ProcessRule(step, new BigDecimal(".03"), "FLAG", "MASS"),
                "DEFAULT",
                Instant.now().minusSeconds(60));

        assertThat(factor).isNotNull();
        assertThat(rule).isNotNull();
        assertThat(phaseThree.activeRule(step, Instant.now()))
                .get()
                .extracting(ProcessRule::allowedLossRatio)
                .isEqualTo(new BigDecimal("0.030000"));
        assertThat(phaseThree.factors(step, Instant.now())).singleElement()
                .extracting(EmissionFactor::code)
                .isEqualTo("FACTOR_" + suffix);
    }

    @Test
    void diamondTraversalConservesClaimsAndImpactsAndDetectsOverclaimWithoutOrphaning() {
        LotDraft source = lot(sourceParty, "SOURCE", "100");
        receive(brandA, source);
        UUID certificate = certificate(brandA, source.id(), LocalDate.now().plusDays(90));
        phaseThree.insertClaim(new ClaimLedgerRow(
                source.id(),
                "RECYCLED_CONTENT",
                source.id(),
                certificate,
                new BigDecimal("100"),
                "kg",
                LocalDate.now().plusDays(90),
                1,
                true));

        LotDraft left = lot(sourceParty, "LEFT", "40");
        LotDraft right = lot(sourceParty, "RIGHT", "60");
        transform(
                brandA,
                "CUT",
                List.of(left, right),
                List.of(link(source, "INPUT"), link(left, "OUTPUT"), link(right, "OUTPUT")),
                List.of(edge(source, left, "40"), edge(source, right, "60")),
                Map.of());
        LotDraft merged = lot(sourceParty, "MERGED", "100");
        transform(
                brandA,
                "WASH_DYE",
                List.of(merged),
                List.of(link(left, "INPUT"), link(right, "INPUT"), link(merged, "OUTPUT")),
                List.of(edge(left, merged, "40"), edge(right, merged, "60")),
                Map.of("claimType", "RECYCLED_CONTENT", "claimedPercent", 120));

        assertThat(phaseThree.claims(List.of(merged.id())))
                .extracting(ClaimLedgerRow::quantity)
                .satisfiesExactly(value -> assertThat(value).isEqualByComparingTo("100"));
        assertThat(phaseThree.impacts(List.of(merged.id())).stream()
                        .map(row -> row.amount())
                        .reduce(BigDecimal.ZERO, BigDecimal::add))
                .isGreaterThan(BigDecimal.ZERO);
        assertThat(lineage.trace(BrandScope.brand(brandA), merged.id(), "backward", 10)
                        .paths())
                .anySatisfy(path -> assertThat(path.lotIds()).contains(source.id(), merged.id()));
        assertThat(phaseThree.findings(
                                BrandScope.brand(brandA), "OVERCLAIMED_CONTENT", null, 0, 10)
                        .totalElements())
                .isEqualTo(1);
        assertThat(phaseThree.findings(BrandScope.brand(brandA), "ORPHAN_LOT", null, 0, 10)
                        .totalElements())
                .isZero();
    }

    @Test
    void expiryEventInvalidatesClaimsAndCreatesFindingAndAlert() {
        LotDraft lot = lot(sourceParty, "EXPIRY", "25");
        receive(brandA, lot);
        UUID certificate = certificate(brandA, lot.id(), LocalDate.now().minusDays(1));
        phaseThree.insertClaim(new ClaimLedgerRow(
                lot.id(),
                "RECYCLED_CONTENT",
                lot.id(),
                certificate,
                new BigDecimal("25"),
                "kg",
                LocalDate.now().minusDays(1),
                1,
                true));

        expiry.scan(LocalDate.now());

        assertThat(phaseThree.certificate(BrandScope.brand(brandA), certificate).status())
                .isEqualTo("EXPIRED");
        assertThat(phaseThree.claims(List.of(lot.id()))).allMatch(row -> !row.eligible());
        assertThat(phaseThree.alerts(BrandScope.brand(brandA), 0, 10).content())
                .extracting("type")
                .contains("EXPIRED");
        assertThat(phaseThree.findings(
                                BrandScope.brand(brandA), "EXPIRED_CERTIFICATE", null, 0, 10)
                        .totalElements())
                .isEqualTo(1);
    }

    @Test
    void crossBrandCertificateIsNotFoundWhileAuditorCanReadIt() throws Exception {
        UUID partyB = insertParty("TRIMS_SUPPLIER");
        grant(brandB, partyB);
        LotDraft lot = lot(partyB, "SECRET-CERT", "5");
        receive(brandB, lot);
        UUID certificate = certificate(brandB, lot.id(), LocalDate.now().plusDays(30));

        mvc.perform(get("/api/v1/evidence/certificates/{id}", certificate)
                        .with(user("phase3-brand-user").roles("BRAND"))
                        .header("X-Brand-Id", brandA))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/evidence/certificates/{id}", certificate)
                        .with(user("auditor").roles("AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(certificate.toString()));
    }

    @Test
    void cuttingLossScalesCertifiedClaimProportionallyWithoutInflation() {
        LotDraft fabric = lot(sourceParty, "FABRIC-80", "100");
        receive(brandA, fabric);
        UUID certificate = certificate(brandA, fabric.id(), LocalDate.now().plusDays(90));
        phaseThree.insertClaim(new ClaimLedgerRow(
                fabric.id(),
                "RECYCLED_CONTENT",
                fabric.id(),
                certificate,
                new BigDecimal("80"),
                "kg",
                LocalDate.now().plusDays(90),
                1,
                true));

        LotDraft cutBody = lot(sourceParty, "CUT-BODY", "56");
        LotDraft cutSleeve = lot(sourceParty, "CUT-SLEEVE", "38");
        transform(
                brandA,
                "CUT",
                List.of(cutBody, cutSleeve),
                List.of(link(fabric, "INPUT"), link(cutBody, "OUTPUT"), link(cutSleeve, "OUTPUT")),
                List.of(edge(fabric, cutBody, "56"), edge(fabric, cutSleeve, "38")),
                Map.of());

        List<ClaimLedgerRow> cutClaims = phaseThree.claims(List.of(cutBody.id(), cutSleeve.id()));
        BigDecimal totalSurviving = cutClaims.stream()
                .map(ClaimLedgerRow::quantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalSurviving).isEqualByComparingTo("75.2");
        assertThat(cutClaims)
                .extracting(ClaimLedgerRow::quantity)
                .satisfiesExactlyInAnyOrder(
                        body -> assertThat(body).isEqualByComparingTo("44.8"),
                        sleeve -> assertThat(sleeve).isEqualByComparingTo("30.4"));

        LotDraft sewn = lot(sourceParty, "SEWN-OVERCLAIM", "94");
        transform(
                brandA,
                "SEW",
                List.of(sewn),
                List.of(link(cutBody, "INPUT"), link(cutSleeve, "INPUT"), link(sewn, "OUTPUT")),
                List.of(edge(cutBody, sewn, "56"), edge(cutSleeve, sewn, "38")),
                Map.of("claimType", "RECYCLED_CONTENT", "claimedPercent", 85));

        assertThat(phaseThree.claims(List.of(sewn.id())))
                .singleElement()
                .extracting(ClaimLedgerRow::quantity)
                .satisfies(qty -> assertThat(qty).isEqualByComparingTo("75.2"));
        assertThat(phaseThree.findings(BrandScope.brand(brandA), "OVERCLAIMED_CONTENT", null, 0, 10)
                        .totalElements())
                .isEqualTo(1);
    }

    private UUID certificate(UUID brand, UUID lot, LocalDate validTo) {
        return phaseThree.insertCertificate(
                brand,
                "GRS",
                "Control Union",
                "CERT-" + UUID.randomUUID(),
                validTo.minusYears(1),
                validTo,
                "test/document",
                "a".repeat(64),
                Map.of(),
                null,
                lot);
    }

    private void receive(UUID brand, LotDraft lot) {
        transform(
                brand,
                "RECEIVE",
                List.of(lot),
                List.of(link(lot, "OUTPUT")),
                List.of(),
                Map.of());
    }

    private void transform(
            UUID brand,
            String process,
            List<LotDraft> newLots,
            List<LotLink> links,
            List<Edge> edges,
            Map<String, Object> payload) {
        events.record(
                BrandScope.allBrandsAuditor(),
                actor,
                new RecordEventCommand(
                        brand,
                        process,
                        process,
                        Instant.now(),
                        null,
                        null,
                        null,
                        newLots,
                        links,
                        edges,
                        payload));
    }

    private LotDraft lot(UUID owner, String code, String mass) {
        return new LotDraft(
                UUID.randomUUID(),
                code + "-" + UUID.randomUUID(),
                "MATERIAL",
                owner,
                null,
                new BigDecimal(mass),
                "kg",
                new BigDecimal(mass),
                null,
                null,
                null,
                Map.of());
    }

    private LotLink link(LotDraft lot, String role) {
        return new LotLink(lot.id(), role, lot.quantity(), "kg", lot.massKg(), null);
    }

    private Edge edge(LotDraft parent, LotDraft child, String mass) {
        BigDecimal value = new BigDecimal(mass);
        return new Edge(
                parent.id(),
                child.id(),
                value,
                "kg",
                value,
                null,
                value.divide(parent.massKg(), 12, java.math.RoundingMode.HALF_UP));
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
                values (?,?,?,?, 'PT', now())
                """,
                id,
                type,
                "Party " + id,
                "Party " + id);
        return id;
    }

    private void grant(UUID brand, UUID party) {
        jdbc.update(
                "insert into app.brand_party_access(brand_id,party_id,relationship_code) values (?,?,'SUPPLY_CHAIN')",
                brand,
                party);
    }

    private void insertBrandUser(UUID brand) {
        UUID userId = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.app_users
                    (id,username,password_hash,display_name,enabled,created_at,updated_at)
                select ?, 'phase3-brand-user', '{noop}unused', 'Phase 3 Brand User', true, now(), now()
                where not exists (select 1 from app.app_users where username='phase3-brand-user')
                """,
                userId);
        UUID actual = jdbc.queryForObject(
                "select id from app.app_users where username='phase3-brand-user'", UUID.class);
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
