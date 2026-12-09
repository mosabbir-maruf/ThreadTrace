package com.threadtrace.adapters.seed;

import com.threadtrace.application.lot.LotEventApplicationService;
import com.threadtrace.application.lot.LotModels.Edge;
import com.threadtrace.application.lot.LotModels.LotDraft;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import com.threadtrace.application.passport.PassportApplicationService;
import com.threadtrace.application.passport.PassportModels.GeneratePassportCommand;
import com.threadtrace.application.passport.PublicPassportCacheStore;
import com.threadtrace.application.phase3.CertificateExpiryService;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimLedgerRow;
import com.threadtrace.application.phase3.PhaseThreeRepository;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.storage.DocumentStoragePort;
import com.threadtrace.application.storage.DocumentStoragePort.DocumentMetadata;
import com.threadtrace.application.storage.DocumentStoragePort.StoredDocument;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Profile("demo")
public class DemoDataSeeder implements ApplicationRunner {
    private static final Logger LOGGER = LoggerFactory.getLogger(DemoDataSeeder.class);

    public static final UUID BRAND_A_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    public static final UUID BRAND_B_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    public static final String DEMO_PASSPORT_CODE = "PP-DEMO-001";

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final LotEventApplicationService lotEvents;
    private final PhaseThreeRepository phaseThree;
    private final PassportApplicationService passports;
    private final CertificateExpiryService expiry;
    private final DocumentStoragePort storage;
    private final PublicPassportCacheStore cacheStore;

    public DemoDataSeeder(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            LotEventApplicationService lotEvents,
            PhaseThreeRepository phaseThree,
            PassportApplicationService passports,
            CertificateExpiryService expiry,
            DocumentStoragePort storage,
            PublicPassportCacheStore cacheStore) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.lotEvents = lotEvents;
        this.phaseThree = phaseThree;
        this.passports = passports;
        this.expiry = expiry;
        this.storage = storage;
        this.cacheStore = cacheStore;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer existing = jdbc.queryForObject(
                "select count(*) from app.passports where passport_code=?",
                Integer.class,
                DEMO_PASSPORT_CODE);
        if (existing != null && existing > 0) {
            if (cacheStore.get("passport:public:" + DEMO_PASSPORT_CODE + ":current").isEmpty()) {
                passports.refresh(DEMO_PASSPORT_CODE);
                LOGGER.info("Demo data already present; warmed empty Redis cache for {}", DEMO_PASSPORT_CODE);
            } else {
                LOGGER.info("Demo data and Redis cache already present for {}", DEMO_PASSPORT_CODE);
            }
            return;
        }

        seedBrandsAndUsers();
        seedSupplyChainAndPassport();
        LOGGER.info("Seeded ThreadTrace demo dataset with passport {}", DEMO_PASSPORT_CODE);
    }

    private void seedBrandsAndUsers() {
        jdbc.update(
                """
                insert into app.brands (id, code, legal_name, status, created_at)
                values (?, 'BRAND_A', 'Nordic Loom Apparel Ltd.', 'ACTIVE', now())
                on conflict (id) do nothing
                """,
                BRAND_A_ID);
        jdbc.update(
                """
                insert into app.brands (id, code, legal_name, status, created_at)
                values (?, 'BRAND_B', 'Atelier Meridian GmbH', 'ACTIVE', now())
                on conflict (id) do nothing
                """,
                BRAND_B_ID);

        String passwordHash = passwordEncoder.encode("threadtrace-demo");
        UUID brandAUserId = ensureUser("brand_a", "Nordic Loom Brand Manager", passwordHash);
        UUID brandBUserId = ensureUser("brand_b", "Atelier Meridian Brand Manager", passwordHash);
        UUID factoryAUserId = ensureUser("factory_a", "Porto Cut & Sew Supervisor", passwordHash);
        UUID auditorUserId = ensureUser("auditor", "Lead Compliance Auditor", passwordHash);

        grantBrandMembership(brandAUserId, BRAND_A_ID, "BRAND_USER");
        grantBrandMembership(brandBUserId, BRAND_B_ID, "BRAND_USER");
        grantBrandMembership(factoryAUserId, BRAND_A_ID, "FACTORY_USER");
        jdbc.update(
                """
                insert into app.user_roles (user_id, role_code)
                values (?, 'ROLE_AUDITOR')
                on conflict do nothing
                """,
                auditorUserId);
    }

    private void seedSupplyChainAndPassport() {
        UUID millPartyId = UUID.fromString("31111111-1111-1111-1111-111111111111");
        UUID factoryPartyId = UUID.fromString("32222222-2222-2222-2222-222222222222");
        UUID dyePartyId = UUID.fromString("33333333-3333-3333-3333-333333333333");
        UUID brandBPartyId = UUID.fromString("34444444-4444-4444-4444-444444444444");

        insertParty(millPartyId, "FABRIC_MILL", "Fiacao Atlantica S.A.", "Fiacao Atlantica", "PT", "SUP-PT-101");
        insertParty(factoryPartyId, "FACTORY", "Confeccoes Barcelos Lda.", "Confeccoes Barcelos", "PT", "SUP-PT-204");
        insertParty(dyePartyId, "DYE_HOUSE", "Tinturaria Cavado S.A.", "Tinturaria Cavado", "PT", "SUP-PT-309");
        insertParty(brandBPartyId, "FACTORY", "Aegean Apparel AS", "Aegean Apparel", "TR", "SUP-TR-990");

        grantPartyAccess(BRAND_A_ID, millPartyId);
        grantPartyAccess(BRAND_A_ID, factoryPartyId);
        grantPartyAccess(BRAND_A_ID, dyePartyId);
        grantPartyAccess(BRAND_B_ID, brandBPartyId);

        UUID millFacilityId = UUID.fromString("41111111-1111-1111-1111-111111111111");
        UUID factoryFacilityId = UUID.fromString("42222222-2222-2222-2222-222222222222");
        UUID dyeFacilityId = UUID.fromString("43333333-3333-3333-3333-333333333333");
        UUID brandBFacilityId = UUID.fromString("44444444-4444-4444-4444-444444444444");

        insertFacility(millFacilityId, millPartyId, "Matosinhos Mill", "PT", "Rua Industrial 48, Matosinhos", 312);
        insertFacility(factoryFacilityId, factoryPartyId, "Barcelos Garment Plant", "PT", "Zona Industrial de Tamel, Lote 14", 428);
        insertFacility(dyeFacilityId, dyePartyId, "Braga Dye House", "PT", "Parque Fabril do Cavado 9, Braga", 165);
        insertFacility(brandBFacilityId, brandBPartyId, "Izmir Sewing Unit", "TR", "Ataturk OSB 10023 Sokak No 7", 520);

        UUID cutLineId = UUID.fromString("51111111-1111-1111-1111-111111111111");
        UUID packLineId = UUID.fromString("52222222-2222-2222-2222-222222222222");
        jdbc.update(
                """
                insert into app.production_lines (id, facility_id, identifier, name, active)
                values (?, ?, 'CUT-LINE-01', 'Automated Cutting Table 1', true)
                on conflict do nothing
                """,
                cutLineId,
                factoryFacilityId);
        jdbc.update(
                """
                insert into app.production_lines (id, facility_id, identifier, name, active)
                values (?, ?, 'PACK-LINE-01', 'Final Packing Line 1', true)
                on conflict do nothing
                """,
                packLineId,
                factoryFacilityId);

        UUID actor = UUID.fromString("61111111-1111-1111-1111-111111111111");
        BrandScope scopeA = BrandScope.brand(BRAND_A_ID);
        Instant baseTime = Instant.now().minus(14, ChronoUnit.DAYS);
        Map<String, Object> attrs = Map.of(
                "fibreComposition", Map.of("Recycled cotton", 80, "Organic cotton", 20),
                "careAndRepair", List.of(
                        "Machine wash cold (30C) on a gentle cycle; line dry in shade.",
                        "Reinforce cuffs or replace buttons at any Nordic Loom repair counter."),
                "endOfLife", List.of(
                        "Pass on, resell, or return for garment take-back while intact.",
                        "Recycle as cotton-rich textile feedstock when worn beyond repair."));

        // Level 0: RECEIVE fabric & trims
        UUID fabLotId = UUID.fromString("70000000-0000-0000-0000-000000000001");
        UUID trimLotId = UUID.fromString("70000000-0000-0000-0000-000000000002");
        lotEvents.record(scopeA, actor, new RecordEventCommand(
                BRAND_A_ID,
                "RECEIVE",
                "RECEIVE",
                baseTime,
                millFacilityId,
                null,
                null,
                List.of(new LotDraft(
                        fabLotId,
                        "DEMO-FAB-REC-01",
                        "FABRIC",
                        millPartyId,
                        millFacilityId,
                        new BigDecimal("100"),
                        "kg",
                        new BigDecimal("100"),
                        null,
                        new BigDecimal("18.5000"),
                        "EUR",
                        attrs)),
                List.of(new LotLink(fabLotId, "OUTPUT", new BigDecimal("100"), "kg", new BigDecimal("100"), null)),
                List.of(),
                Map.of("batch", "MILL-LOT-884")));
        lotEvents.record(scopeA, actor, new RecordEventCommand(
                BRAND_A_ID,
                "RECEIVE",
                "RECEIVE",
                baseTime.plus(1, ChronoUnit.HOURS),
                millFacilityId,
                null,
                null,
                List.of(new LotDraft(
                        trimLotId,
                        "DEMO-TRIM-REC-01",
                        "TRIMS",
                        millPartyId,
                        millFacilityId,
                        new BigDecimal("10"),
                        "kg",
                        new BigDecimal("10"),
                        null,
                        new BigDecimal("6.2000"),
                        "EUR",
                        attrs)),
                List.of(new LotLink(trimLotId, "OUTPUT", new BigDecimal("10"), "kg", new BigDecimal("10"), null)),
                List.of(),
                Map.of()));

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        StoredDocument grsDoc = storeDemoDocument("grs-2026.pdf", "Demo GRS 4.0 Certificate");
        StoredDocument oekoDoc = storeDemoDocument("oeko-2026.pdf", "Demo OEKO-TEX Certificate");
        UUID grsCertId = phaseThree.insertCertificate(
                BRAND_A_ID,
                "GRS",
                "Control Union Certifications",
                "CU-GRS-2026-001",
                today.minusDays(45),
                today.plusDays(180),
                grsDoc.storageKey(),
                grsDoc.sha256(),
                Map.of("standard", "GRS 4.0"),
                null,
                fabLotId);
        phaseThree.insertClaim(new ClaimLedgerRow(
                fabLotId,
                "RECYCLED_CONTENT",
                fabLotId,
                grsCertId,
                new BigDecimal("80"),
                "kg",
                today.plusDays(180),
                1,
                true));

        // Second certificate expiring within 15 days for the 30-day expiry dashboard
        phaseThree.insertCertificate(
                BRAND_A_ID,
                "OEKO_TEX",
                "CITEVE",
                "OTX-2026-015",
                today.minusDays(350),
                today.plusDays(15),
                oekoDoc.storageKey(),
                oekoDoc.sha256(),
                Map.of("standard", "Standard 100"),
                null,
                trimLotId);
        expiry.scan(today);

        // Level 1: CUT into body & sleeve bundles
        UUID cutBodyId = UUID.fromString("70000000-0000-0000-0000-000000000003");
        UUID cutSleeveId = UUID.fromString("70000000-0000-0000-0000-000000000004");
        lotEvents.record(scopeA, actor, new RecordEventCommand(
                BRAND_A_ID,
                "CUT",
                "CUT",
                baseTime.plus(1, ChronoUnit.DAYS),
                factoryFacilityId,
                cutLineId,
                null,
                List.of(
                        new LotDraft(
                                cutBodyId,
                                "DEMO-CUT-BODY-01",
                                "CUT_BUNDLE",
                                factoryPartyId,
                                factoryFacilityId,
                                new BigDecimal("120"),
                                "pieces",
                                new BigDecimal("56"),
                                120,
                                null,
                                null,
                                attrs),
                        new LotDraft(
                                cutSleeveId,
                                "DEMO-CUT-SLEEVE-01",
                                "CUT_BUNDLE",
                                factoryPartyId,
                                factoryFacilityId,
                                new BigDecimal("120"),
                                "pieces",
                                new BigDecimal("38"),
                                120,
                                null,
                                null,
                                attrs)),
                List.of(
                        new LotLink(fabLotId, "INPUT", new BigDecimal("100"), "kg", new BigDecimal("100"), null),
                        new LotLink(cutBodyId, "OUTPUT", new BigDecimal("120"), "pieces", new BigDecimal("56"), 120),
                        new LotLink(cutSleeveId, "OUTPUT", new BigDecimal("120"), "pieces", new BigDecimal("38"), 120)),
                List.of(
                        new Edge(fabLotId, cutBodyId, new BigDecimal("56"), "kg", new BigDecimal("56"), 120, new BigDecimal("0.60")),
                        new Edge(fabLotId, cutSleeveId, new BigDecimal("38"), "kg", new BigDecimal("38"), 120, new BigDecimal("0.40"))),
                Map.of()));

        // Level 2: SEW (merge body + sleeve + trims)
        UUID sewId = UUID.fromString("70000000-0000-0000-0000-000000000005");
        lotEvents.record(scopeA, actor, new RecordEventCommand(
                BRAND_A_ID,
                "SEW",
                "SEW",
                baseTime.plus(2, ChronoUnit.DAYS),
                factoryFacilityId,
                null,
                null,
                List.of(new LotDraft(
                        sewId,
                        "DEMO-SEW-01",
                        "GARMENT_WIP",
                        factoryPartyId,
                        factoryFacilityId,
                        new BigDecimal("120"),
                        "pieces",
                        new BigDecimal("100"),
                        120,
                        null,
                        null,
                        attrs)),
                List.of(
                        new LotLink(cutBodyId, "INPUT", new BigDecimal("120"), "pieces", new BigDecimal("56"), 120),
                        new LotLink(cutSleeveId, "INPUT", new BigDecimal("120"), "pieces", new BigDecimal("38"), 120),
                        new LotLink(trimLotId, "INPUT", new BigDecimal("10"), "kg", new BigDecimal("10"), null),
                        new LotLink(sewId, "OUTPUT", new BigDecimal("120"), "pieces", new BigDecimal("100"), 120)),
                List.of(
                        new Edge(cutBodyId, sewId, new BigDecimal("120"), "pieces", new BigDecimal("56"), 120, new BigDecimal("0.54")),
                        new Edge(cutSleeveId, sewId, new BigDecimal("120"), "pieces", new BigDecimal("38"), 120, new BigDecimal("0.36")),
                        new Edge(trimLotId, sewId, new BigDecimal("10"), "kg", new BigDecimal("10"), null, new BigDecimal("0.10"))),
                Map.of()));

        // Level 3: WASH_DYE
        UUID dyeId = UUID.fromString("70000000-0000-0000-0000-000000000006");
        lotEvents.record(scopeA, actor, new RecordEventCommand(
                BRAND_A_ID,
                "WASH_DYE",
                "WASH_DYE",
                baseTime.plus(3, ChronoUnit.DAYS),
                dyeFacilityId,
                null,
                null,
                List.of(new LotDraft(
                        dyeId,
                        "DEMO-DYE-01",
                        "GARMENT_WIP",
                        dyePartyId,
                        dyeFacilityId,
                        new BigDecimal("120"),
                        "pieces",
                        new BigDecimal("96"),
                        120,
                        null,
                        null,
                        attrs)),
                List.of(
                        new LotLink(sewId, "INPUT", new BigDecimal("120"), "pieces", new BigDecimal("100"), 120),
                        new LotLink(dyeId, "OUTPUT", new BigDecimal("120"), "pieces", new BigDecimal("96"), 120)),
                List.of(new Edge(sewId, dyeId, new BigDecimal("120"), "pieces", new BigDecimal("96"), 120, BigDecimal.ONE)),
                Map.of()));

        // Level 4: FINISH
        UUID finishId = UUID.fromString("70000000-0000-0000-0000-000000000007");
        lotEvents.record(scopeA, actor, new RecordEventCommand(
                BRAND_A_ID,
                "FINISH",
                "FINISH",
                baseTime.plus(4, ChronoUnit.DAYS),
                factoryFacilityId,
                null,
                null,
                List.of(new LotDraft(
                        finishId,
                        "DEMO-FIN-01",
                        "GARMENT_WIP",
                        factoryPartyId,
                        factoryFacilityId,
                        new BigDecimal("120"),
                        "pieces",
                        new BigDecimal("94"),
                        120,
                        null,
                        null,
                        attrs)),
                List.of(
                        new LotLink(dyeId, "INPUT", new BigDecimal("120"), "pieces", new BigDecimal("96"), 120),
                        new LotLink(finishId, "OUTPUT", new BigDecimal("120"), "pieces", new BigDecimal("94"), 120)),
                List.of(new Edge(dyeId, finishId, new BigDecimal("120"), "pieces", new BigDecimal("94"), 120, BigDecimal.ONE)),
                Map.of()));

        // Level 5: PACK
        UUID packId = UUID.fromString("70000000-0000-0000-0000-000000000008");
        lotEvents.record(scopeA, actor, new RecordEventCommand(
                BRAND_A_ID,
                "PACK",
                "PACK",
                baseTime.plus(5, ChronoUnit.DAYS),
                factoryFacilityId,
                packLineId,
                null,
                List.of(new LotDraft(
                        packId,
                        "DEMO-PACK-01",
                        "CARTON",
                        factoryPartyId,
                        factoryFacilityId,
                        new BigDecimal("6"),
                        "cartons",
                        new BigDecimal("94"),
                        120,
                        null,
                        null,
                        attrs)),
                List.of(
                        new LotLink(finishId, "INPUT", new BigDecimal("120"), "pieces", new BigDecimal("94"), 120),
                        new LotLink(packId, "OUTPUT", new BigDecimal("6"), "cartons", new BigDecimal("94"), 120)),
                List.of(new Edge(finishId, packId, new BigDecimal("6"), "cartons", new BigDecimal("94"), 120, BigDecimal.ONE)),
                Map.of()));

        // Level 6: SHIP
        UUID shipId = UUID.fromString("70000000-0000-0000-0000-000000000009");
        lotEvents.record(scopeA, actor, new RecordEventCommand(
                BRAND_A_ID,
                "SHIP",
                "SHIP",
                baseTime.plus(6, ChronoUnit.DAYS),
                factoryFacilityId,
                packLineId,
                null,
                List.of(new LotDraft(
                        shipId,
                        "DEMO-SHIP-01",
                        "GARMENT",
                        factoryPartyId,
                        factoryFacilityId,
                        new BigDecimal("6"),
                        "cartons",
                        new BigDecimal("94"),
                        120,
                        new BigDecimal("24.9000"),
                        "EUR",
                        attrs)),
                List.of(
                        new LotLink(packId, "INPUT", new BigDecimal("6"), "cartons", new BigDecimal("94"), 120),
                        new LotLink(shipId, "OUTPUT", new BigDecimal("6"), "cartons", new BigDecimal("94"), 120)),
                List.of(new Edge(packId, shipId, new BigDecimal("6"), "cartons", new BigDecimal("94"), 120, BigDecimal.ONE)),
                Map.of("shipmentCode", "SHP-DEMO-2026-01")));

        // Seed Brand B lot for tenant-isolation demos
        UUID brandBLotId = UUID.fromString("70000000-0000-0000-0000-000000000099");
        lotEvents.record(BrandScope.brand(BRAND_B_ID), actor, new RecordEventCommand(
                BRAND_B_ID,
                "RECEIVE",
                "RECEIVE",
                baseTime,
                brandBFacilityId,
                null,
                null,
                List.of(new LotDraft(
                        brandBLotId,
                        "DEMO-BRANDB-LOT-01",
                        "GARMENT",
                        brandBPartyId,
                        brandBFacilityId,
                        new BigDecimal("50"),
                        "pieces",
                        new BigDecimal("25"),
                        50,
                        new BigDecimal("31.0000"),
                        "EUR",
                        attrs)),
                List.of(new LotLink(brandBLotId, "OUTPUT", new BigDecimal("50"), "pieces", new BigDecimal("25"), 50)),
                List.of(),
                Map.of()));

        passports.generate(
                BrandScope.allBrandsAuditor(),
                actor,
                new GeneratePassportCommand(BRAND_A_ID, DEMO_PASSPORT_CODE, "OVERSHIRT-AW26", shipId));
    }

    private UUID ensureUser(String username, String displayName, String passwordHash) {
        UUID candidate = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.app_users
                    (id, username, password_hash, display_name, enabled, created_at, updated_at)
                select ?, ?, ?, ?, true, now(), now()
                where not exists (select 1 from app.app_users where lower(username)=lower(?))
                """,
                candidate,
                username,
                passwordHash,
                displayName,
                username);
        return jdbc.queryForObject(
                "select id from app.app_users where lower(username)=lower(?)",
                UUID.class,
                username);
    }

    private void grantBrandMembership(UUID userId, UUID brandId, String roleCode) {
        jdbc.update(
                """
                insert into app.user_brand_memberships (user_id, brand_id, role_code, created_at)
                values (?, ?, ?, now())
                on conflict do nothing
                """,
                userId,
                brandId,
                roleCode);
    }

    private void insertParty(
            UUID id, String type, String legalName, String displayName, String country, String extId) {
        jdbc.update(
                """
                insert into app.parties
                    (id, party_type_code, legal_name, public_display_name, country_code, external_identifier, created_at)
                values (?, ?, ?, ?, ?, ?, now())
                on conflict (id) do nothing
                """,
                id,
                type,
                legalName,
                displayName,
                country,
                extId);
    }

    private void grantPartyAccess(UUID brandId, UUID partyId) {
        jdbc.update(
                """
                insert into app.brand_party_access (brand_id, party_id, relationship_code)
                values (?, ?, 'SUPPLY_CHAIN')
                on conflict do nothing
                """,
                brandId,
                partyId);
    }

    private void insertFacility(
            UUID id, UUID partyId, String name, String country, String address, int workerCount) {
        jdbc.update(
                """
                insert into app.facilities
                    (id, party_id, name, country_code, exact_address, worker_count, created_at)
                values (?, ?, ?, ?, ?, ?, now())
                on conflict (id) do nothing
                """,
                id,
                partyId,
                name,
                country,
                address,
                workerCount);
    }

    private StoredDocument storeDemoDocument(String filename, String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        try {
            return storage.store(
                    new ByteArrayInputStream(bytes),
                    new DocumentMetadata(filename, "application/pdf", bytes.length));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to store demo certificate document", exception);
        }
    }
}
