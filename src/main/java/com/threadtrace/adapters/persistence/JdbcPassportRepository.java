package com.threadtrace.adapters.persistence;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.passport.PassportModels.*;
import com.threadtrace.application.passport.PassportRepository;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JdbcPassportRepository implements PassportRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public JdbcPassportRepository(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override
    public PassportBuildSource buildSource(
            GeneratePassportCommand command, UUID actorId, Instant generatedAt) {
        Shipment shipment = jdbc.query(
                        """
                        select id,brand_id,mass_kg,piece_count,material_attributes::text
                        from app.lots where id=? and brand_id=?
                        """,
                        (rs, row) -> new Shipment(
                                rs.getObject("id", UUID.class),
                                rs.getObject("brand_id", UUID.class),
                                rs.getBigDecimal("mass_kg"),
                                (Integer) rs.getObject("piece_count"),
                                map(rs.getString("material_attributes"))),
                        command.shipmentId(),
                        command.brandId())
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Shipment was not found"));
        Existing existing = jdbc.query(
                        """
                        select id,brand_id,style_code,shipment_id,current_version
                        from app.passports where passport_code=? for update
                        """,
                        (rs, row) -> new Existing(
                                rs.getObject(1, UUID.class),
                                rs.getObject(2, UUID.class),
                                rs.getString(3),
                                rs.getObject(4, UUID.class),
                                rs.getInt(5)),
                        command.passportCode())
                .stream()
                .findFirst()
                .orElse(null);
        if (existing != null
                && (!existing.brandId().equals(command.brandId())
                        || !existing.styleCode().equals(command.styleCode())
                        || !existing.shipmentId().equals(command.shipmentId()))) {
            throw new ResourceNotFoundException("Passport was not found");
        }
        UUID passportId = existing == null ? UUID.randomUUID() : existing.id();
        int version = existing == null ? 1 : existing.version() + 1;
        List<UUID> upstream = upstream(command.brandId(), command.shipmentId());
        long sourceRevision = upstream.isEmpty()
                ? 0L
                : Optional.ofNullable(jdbc.queryForObject(
                                """
                                select coalesce(sum(latest_seq), 0)
                                from (
                                    select max(sequence_no) as latest_seq
                                    from app.lot_event_chain
                                    where lot_id=any(?)
                                    group by lot_id
                                ) seqs
                                """,
                                Long.class,
                                JdbcSupport.uuidArray(upstream)))
                        .orElse(0L);
        List<String> findings = findings(upstream);
        boolean orphan = findings.contains("ORPHAN_LOT");
        boolean overclaimed = findings.contains("OVERCLAIMED_CONTENT");
        boolean blocking = findings.stream()
                .anyMatch(type -> type.equals("EXCESS_PROCESS_LOSS") || type.equals("EXPIRED_CERTIFICATE"));
        return new PassportBuildSource(
                passportId,
                command.brandId(),
                command.passportCode(),
                version,
                command.styleCode(),
                command.shipmentId(),
                actorId,
                sourceRevision,
                generatedAt,
                fibreComposition(shipment.attributes()),
                journey(upstream),
                claims(shipment, orphan, overclaimed, blocking),
                footprint(shipment),
                stringList(shipment.attributes(), "careAndRepair", List.of(
                        "Wash only when needed and follow the sewn-in care label.",
                        "Repair small tears early to extend the garment's useful life.")),
                stringList(shipment.attributes(), "endOfLife", List.of(
                        "Reuse, resell or donate while the garment remains wearable.",
                        "Use a textile collection service when reuse is no longer possible.")),
                internalSupplierIds(upstream),
                confidentialSuppliers(upstream),
                findings,
                rootHash(upstream));
    }

    @Override
    public void save(BuiltPassport passport) {
        PassportBuildSource source = passport.source();
        if (source.version() == 1) {
            jdbc.update(
                    """
                    insert into app.passports
                        (id,brand_id,passport_code,style_code,shipment_id,current_version,status,created_at)
                    values (?,?,?,?,?,1,'PUBLISHED',?)
                    """,
                    source.passportId(),
                    source.brandId(),
                    source.passportCode(),
                    source.styleCode(),
                    source.shipmentId(),
                    Timestamp.from(source.generatedAt()));
        } else {
            jdbc.update(
                    """
                    update app.passport_versions set superseded_at=?
                    where passport_id=? and version=? and superseded_at is null
                    """,
                    Timestamp.from(source.generatedAt()),
                    source.passportId(),
                    source.version() - 1);
            jdbc.update(
                    "update app.passports set current_version=? where id=?",
                    source.version(),
                    source.passportId());
        }
        jdbc.update(
                """
                insert into app.passport_versions
                    (passport_id,version,generated_at,generated_by,source_revision,
                     public_snapshot,brand_snapshot,auditor_snapshot,upstream_root_hash,
                     snapshot_sha256,superseded_at)
                values (?,?,?,?,?,?::jsonb,?::jsonb,?::jsonb,?,?,null)
                """,
                source.passportId(),
                source.version(),
                Timestamp.from(source.generatedAt()),
                source.generatedBy(),
                source.sourceRevision(),
                json(passport.publicSnapshot()),
                json(passport.brandSnapshot()),
                json(passport.auditorSnapshot()),
                HexFormat.of().parseHex(source.upstreamRootHash()),
                HexFormat.of().parseHex(passport.snapshotSha256()));
        jdbc.update(
                """
                insert into app.passport_public_projection
                    (passport_code,version,public_snapshot,earliest_claim_expiry,etag,generated_at)
                values (?,?,?::jsonb,?,?,?)
                """,
                source.passportCode(),
                source.version(),
                json(passport.publicSnapshot()),
                passport.earliestClaimExpiry() == null
                        ? null
                        : Timestamp.from(passport.earliestClaimExpiry()),
                passport.etag(),
                Timestamp.from(source.generatedAt()));
    }

    @Override
    public PageResult<PassportSummary> list(BrandScope scope, int page, int size) {
        String where = scope.auditor() ? "" : " where brand_id=?";
        Object[] args = scope.auditor()
                ? new Object[] {size, (long) page * size}
                : new Object[] {scope.brandId().orElseThrow(), size, (long) page * size};
        List<PassportSummary> content = jdbc.query(
                "select * from app.passports" + where + " order by created_at desc,id limit ? offset ?",
                this::summary,
                args);
        Long total = scope.auditor()
                ? jdbc.queryForObject("select count(*) from app.passports", Long.class)
                : jdbc.queryForObject(
                        "select count(*) from app.passports where brand_id=?",
                        Long.class,
                        scope.brandId().orElseThrow());
        return new PageResult<>(content, page, size, total == null ? 0 : total);
    }

    @Override
    public PageResult<PassportVersionSummary> versions(
            BrandScope scope, String code, int page, int size) {
        String scopeSql = scope.auditor() ? "" : " and p.brand_id=?";
        List<Object> args = new ArrayList<>();
        args.add(code);
        if (!scope.auditor()) args.add(scope.brandId().orElseThrow());
        Long total = jdbc.queryForObject(
                """
                select count(*) from app.passport_versions v
                join app.passports p on p.id=v.passport_id
                where p.passport_code=?
                """ + scopeSql,
                Long.class,
                args.toArray());
        if (total == null || total == 0) throw new ResourceNotFoundException("Passport was not found");
        args.add(size);
        args.add((long) page * size);
        List<PassportVersionSummary> content = jdbc.query(
                """
                select v.version,v.generated_at,p.current_version
                from app.passport_versions v join app.passports p on p.id=v.passport_id
                where p.passport_code=?
                """ + scopeSql + " order by v.version desc limit ? offset ?",
                (rs, row) -> new PassportVersionSummary(
                        rs.getInt(1), rs.getTimestamp(2).toInstant(), rs.getInt(1) == rs.getInt(3)),
                args.toArray());
        return new PageResult<>(content, page, size, total);
    }

    @Override
    public Optional<BrandPassportSnapshot> brandSnapshot(
            BrandScope scope, String code, Integer version) {
        return snapshot(scope, code, version, "brand_snapshot", BrandPassportSnapshot.class);
    }

    @Override
    public Optional<AuditorPassportSnapshot> auditorSnapshot(String code, Integer version) {
        return snapshot(BrandScope.allBrandsAuditor(), code, version, "auditor_snapshot", AuditorPassportSnapshot.class);
    }

    @Override
    public Optional<PublicProjection> publicProjection(String code, Integer version) {
        return jdbc.query(
                        """
                        select x.passport_code,x.version,x.public_snapshot::text,x.etag,x.generated_at
                        from app.passport_public_projection x
                        join app.passports p on p.passport_code=x.passport_code
                        where x.passport_code=? and x.version=coalesce(?,p.current_version)
                        """,
                        (rs, row) -> new PublicProjection(
                                rs.getString(1),
                                rs.getInt(2),
                                rs.getString(3),
                                rs.getString(4),
                                rs.getTimestamp(5).toInstant()),
                        code,
                        version)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<GeneratePassportCommand> regenerationCommand(String code) {
        return jdbc.query(
                        """
                        select brand_id,passport_code,style_code,shipment_id
                        from app.passports where passport_code=?
                        """,
                        (rs, row) -> new GeneratePassportCommand(
                                rs.getObject(1, UUID.class),
                                rs.getString(2),
                                rs.getString(3),
                                rs.getObject(4, UUID.class)),
                        code)
                .stream()
                .findFirst();
    }

    @Override
    public List<String> affectedByCertificate(UUID certificateId) {
        return jdbc.queryForList(
                """
                with recursive affected(lot_id) as (
                    select distinct lot_id from app.lot_claim_ledger where certificate_id=?
                    union
                    select e.child_lot_id from affected a
                    join app.lot_edges e on e.parent_lot_id=a.lot_id
                )
                select distinct p.passport_code from app.passports p
                join affected a on a.lot_id=p.shipment_id
                """,
                String.class,
                certificateId);
    }

    @Override
    public List<String> affectedByLot(UUID lotId) {
        return jdbc.queryForList(
                """
                with recursive affected(lot_id) as (
                    select ?::uuid
                    union
                    select e.child_lot_id from affected a
                    join app.lot_edges e on e.parent_lot_id=a.lot_id
                )
                select distinct p.passport_code from app.passports p
                join affected a on a.lot_id=p.shipment_id
                """,
                String.class,
                lotId);
    }

    private <T> Optional<T> snapshot(
            BrandScope scope, String code, Integer version, String column, Class<T> type) {
        String scoped = scope.auditor() ? "" : " and p.brand_id=?";
        Object[] args = scope.auditor()
                ? new Object[] {code, version}
                : new Object[] {code, version, scope.brandId().orElseThrow()};
        return jdbc.query(
                        """
                        select v.%s::text from app.passport_versions v
                        join app.passports p on p.id=v.passport_id
                        where p.passport_code=? and v.version=coalesce(?,p.current_version)
                        """.formatted(column) + scoped,
                        (rs, row) -> read(rs.getString(1), type),
                        args)
                .stream()
                .findFirst();
    }

    private List<UUID> upstream(UUID brandId, UUID lotId) {
        return jdbc.queryForList(
                """
                with recursive up(id,visited) as (
                    select ?::uuid,array[?::uuid]
                    union all
                    select e.parent_lot_id,u.visited||e.parent_lot_id
                    from up u join app.lot_edges e on e.child_lot_id=u.id and e.brand_id=?
                    where not e.parent_lot_id=any(u.visited)
                )
                select distinct id from up
                """,
                UUID.class,
                lotId,
                lotId,
                brandId);
    }

    private List<JourneyStage> journey(List<UUID> lots) {
        if (lots.isEmpty()) {
            return List.of();
        }
        Map<JourneyStage, StageMeta> ordered = new LinkedHashMap<>();
        jdbc.query(
                """
                select e.process_step_code,
                       p.country_code,
                       to_char(e.occurred_at at time zone 'UTC','YYYY-MM') as stage_month,
                       min(e.occurred_at) as first_occurred_at,
                       coalesce(s.sequence_hint, 999) as sequence_hint
                from app.event_lot_links l
                join app.lot_events e on e.id=l.event_id
                join app.lots x on x.id=l.lot_id
                join app.parties p on p.id=x.owner_party_id
                left join app.config_process_steps s on s.code=e.process_step_code
                where l.lot_id=any(?)
                group by e.process_step_code,p.country_code,stage_month,s.sequence_hint
                """,
                (rs, row) -> {
                    var stage = new JourneyStage(rs.getString(1), rs.getString(2), rs.getString(3));
                    var meta = new StageMeta(
                            rs.getTimestamp(4).toInstant(),
                            rs.getInt(5),
                            pipelineRank(rs.getString(1)));
                    ordered.merge(stage, meta, (left, right) -> new StageMeta(
                            left.firstOccurredAt().isBefore(right.firstOccurredAt())
                                    ? left.firstOccurredAt()
                                    : right.firstOccurredAt(),
                            Math.min(left.sequenceHint(), right.sequenceHint()),
                            Math.min(left.pipelineRank(), right.pipelineRank())));
                    return stage;
                },
                JdbcSupport.uuidArray(lots));
        return ordered.entrySet().stream()
                .sorted(Comparator.<Map.Entry<JourneyStage, StageMeta>, Instant>comparing(
                                e -> e.getValue().firstOccurredAt())
                        .thenComparingInt(e -> e.getValue().sequenceHint())
                        .thenComparingInt(e -> e.getValue().pipelineRank())
                        .thenComparing(e -> e.getKey().processStep())
                        .thenComparing(e -> e.getKey().countryCode()))
                .map(Map.Entry::getKey)
                .toList();
    }

    private static int pipelineRank(String step) {
        return switch (step) {
            case "RECEIVE" -> 10;
            case "CUT" -> 20;
            case "SEW" -> 30;
            case "WASH_DYE" -> 40;
            case "FINISH" -> 50;
            case "PACK" -> 60;
            case "SHIP" -> 70;
            default -> 999;
        };
    }

    private record StageMeta(Instant firstOccurredAt, int sequenceHint, int pipelineRank) {}

    private List<BuildClaim> claims(
            Shipment shipment, boolean orphan, boolean overclaimed, boolean blocking) {
        if (shipment.massKg() == null || shipment.massKg().signum() == 0) return List.of();
        return jdbc.query(
                """
                select l.claim_type_code,ct.public_label,sum(l.quantity) quantity,
                       c.certificate_type_code,c.certificate_number,c.valid_from,c.valid_to,
                       bool_and(l.eligible),bool_and(c.status='ACTIVE'),
                       bool_and(l.claim_type_code=any(t.supported_claim_codes))
                from app.lot_claim_ledger l
                join app.certificates c on c.id=l.certificate_id
                join app.config_certificate_types t on t.code=c.certificate_type_code
                join app.config_claim_types ct on ct.code=l.claim_type_code
                where l.lot_id=?
                  and l.calculation_version=(
                    select max(x.calculation_version) from app.lot_claim_ledger x
                    where x.lot_id=l.lot_id and x.claim_type_code=l.claim_type_code
                      and x.provenance_lot_id=l.provenance_lot_id and x.certificate_id=l.certificate_id)
                group by l.claim_type_code,ct.public_label,c.certificate_type_code,
                         c.certificate_number,c.valid_from,c.valid_to
                """,
                (rs, row) -> new BuildClaim(
                        rs.getString(1),
                        rs.getString(2),
                        rs.getBigDecimal(3)
                                .multiply(BigDecimal.valueOf(100))
                                .divide(shipment.massKg(), 6, RoundingMode.HALF_UP),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getObject(6, LocalDate.class).atStartOfDay(ZoneOffset.UTC).toInstant(),
                        rs.getObject(7, LocalDate.class)
                                .plusDays(1)
                                .atStartOfDay(ZoneOffset.UTC)
                                .toInstant()
                                .minusNanos(1),
                        rs.getBoolean(8),
                        rs.getBoolean(9),
                        rs.getBoolean(10),
                        overclaimed,
                        orphan,
                        blocking),
                shipment.id());
    }

    private Footprint footprint(Shipment shipment) {
        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        jdbc.query(
                        """
                        select impact_type_code, sum(amount)
                        from (
                            select distinct on (impact_type_code, provenance_event_id)
                                   impact_type_code, amount
                            from app.lot_impact_ledger
                            where lot_id=?
                            order by impact_type_code, provenance_event_id, calculation_version desc
                        ) latest
                        group by impact_type_code
                        """,
                        (rs, row) -> Map.entry(rs.getString(1), rs.getBigDecimal(2)),
                        shipment.id())
                .forEach(entry -> totals.put(entry.getKey(), entry.getValue()));
        BigDecimal pieces = BigDecimal.valueOf(
                shipment.pieceCount() == null || shipment.pieceCount() <= 0 ? 1 : shipment.pieceCount());
        return new Footprint(
                perPiece(totals, "WATER", pieces),
                perPiece(totals, "ENERGY", pieces),
                perPiece(totals, "CO2E", pieces));
    }

    private BigDecimal perPiece(Map<String, BigDecimal> values, String key, BigDecimal pieces) {
        return values.getOrDefault(key, BigDecimal.ZERO).divide(pieces, 6, RoundingMode.HALF_UP);
    }

    private List<String> findings(List<UUID> lots) {
        if (lots.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList(
                """
                select distinct finding_type_code from app.quality_findings
                where lot_id=any(?) and status='OPEN'
                order by finding_type_code
                """,
                String.class,
                JdbcSupport.uuidArray(lots));
    }

    private List<String> internalSupplierIds(List<UUID> lots) {
        if (lots.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList(
                """
                select distinct coalesce(p.external_identifier,p.id::text) as ext_id
                from app.lots l
                join app.parties p on p.id=l.owner_party_id
                where l.id=any(?)
                order by ext_id
                """,
                String.class,
                JdbcSupport.uuidArray(lots));
    }

    private List<ConfidentialSupplier> confidentialSuppliers(List<UUID> lots) {
        if (lots.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                """
                select distinct p.id,p.legal_name,f.exact_address,f.worker_count,l.unit_price,l.currency
                from app.lots l join app.parties p on p.id=l.owner_party_id
                left join app.facilities f on f.id=l.facility_id where l.id=any(?)
                """,
                (rs, row) -> new ConfidentialSupplier(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        (Integer) rs.getObject(4),
                        rs.getBigDecimal(5),
                        rs.getString(6)),
                JdbcSupport.uuidArray(lots));
    }

    @SuppressWarnings("unchecked")
    private Map<String, BigDecimal> fibreComposition(Map<String, Object> attributes) {
        Object value = attributes.get("fibreComposition");
        if (!(value instanceof Map<?, ?> source)) return Map.of("Unspecified", BigDecimal.valueOf(100));
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        source.forEach((key, amount) -> result.put(key.toString(), new BigDecimal(amount.toString())));
        return result;
    }

    private List<String> stringList(
            Map<String, Object> attributes, String key, List<String> fallback) {
        Object value = attributes.get(key);
        if (!(value instanceof List<?> list)) return fallback;
        return list.stream().map(Object::toString).toList();
    }

    private String rootHash(List<UUID> lots) {
        try {
            Map<UUID, byte[]> latest = new HashMap<>(lots.size());
            if (!lots.isEmpty()) {
                jdbc.query(
                        """
                        select distinct on (lot_id) lot_id, event_hash
                        from app.lot_event_chain
                        where lot_id=any(?)
                        order by lot_id, sequence_no desc
                        """,
                        rs -> {
                            latest.put(rs.getObject(1, UUID.class), rs.getBytes(2));
                        },
                        JdbcSupport.uuidArray(lots));
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            lots.stream().sorted().forEach(id -> {
                byte[] hash = latest.getOrDefault(id, id.toString().getBytes(StandardCharsets.UTF_8));
                digest.update(hash);
            });
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private PassportSummary summary(ResultSet rs, int row) throws SQLException {
        return new PassportSummary(
                rs.getString("passport_code"),
                rs.getObject("brand_id", UUID.class),
                rs.getString("style_code"),
                rs.getObject("shipment_id", UUID.class),
                rs.getInt("current_version"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant());
    }

    private String json(Object value) {
        return JdbcSupport.toJson(mapper, value);
    }

    private Map<String, Object> map(String value) {
        return JdbcSupport.readMap(mapper, value);
    }

    private <T> T read(String value, Class<T> type) {
        return JdbcSupport.readValue(mapper, value, type);
    }

    private record Shipment(
            UUID id, UUID brandId, BigDecimal massKg, Integer pieceCount, Map<String, Object> attributes) {}

    private record Existing(
            UUID id, UUID brandId, String styleCode, UUID shipmentId, int version) {}
}
