package com.threadtrace.adapters.persistence;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.lot.LotModels.ChainEntry;
import com.threadtrace.application.lot.LotModels.Edge;
import com.threadtrace.application.lot.LotModels.LotDraft;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.lot.TraceabilityRepository;
import com.threadtrace.application.party.PartyModels.CreateFacility;
import com.threadtrace.application.party.PartyModels.CreateParty;
import com.threadtrace.application.party.PartyModels.CreateProductionLine;
import com.threadtrace.application.party.PartyModels.FacilityView;
import com.threadtrace.application.party.PartyModels.PartyView;
import com.threadtrace.application.party.PartyModels.ProductionLineView;
import com.threadtrace.application.party.PartyRepository;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JdbcThreadTraceRepository implements PartyRepository, TraceabilityRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public JdbcThreadTraceRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public PartyView createParty(UUID id, CreateParty command) {
        Instant now = Instant.now();
        jdbc.update(
                """
                insert into app.parties
                    (id, party_type_code, legal_name, public_display_name, country_code,
                     external_identifier, created_at)
                values (?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                command.partyTypeCode(),
                command.legalName(),
                command.publicDisplayName(),
                command.countryCode(),
                command.externalIdentifier(),
                Timestamp.from(now));
        return new PartyView(
                id,
                command.partyTypeCode(),
                command.legalName(),
                command.publicDisplayName(),
                command.countryCode(),
                command.externalIdentifier(),
                now);
    }

    @Override
    public PageResult<PartyView> listParties(UUID brandId, boolean auditor, int page, int size) {
        String where = auditor
                ? ""
                : " join app.brand_party_access a on a.party_id = p.id where a.brand_id = ? ";
        Object[] args = auditor
                ? new Object[] {size, (long) page * size}
                : new Object[] {brandId, size, (long) page * size};
        List<PartyView> content = jdbc.query(
                """
                select p.id, p.party_type_code, p.legal_name, p.public_display_name,
                       p.country_code, p.external_identifier, p.created_at
                from app.parties p
                """
                        + where
                        + " order by p.created_at desc, p.id limit ? offset ?",
                partyMapper(),
                args);
        Long total = auditor
                ? jdbc.queryForObject("select count(*) from app.parties", Long.class)
                : jdbc.queryForObject(
                        """
                        select count(*) from app.parties p
                        join app.brand_party_access a on a.party_id=p.id
                        where a.brand_id=?
                        """,
                        Long.class,
                        brandId);
        return new PageResult<>(content, page, size, total == null ? 0 : total);
    }

    @Override
    public FacilityView createFacility(UUID id, CreateFacility command) {
        Instant now = Instant.now();
        jdbc.update(
                """
                insert into app.facilities
                    (id, party_id, name, country_code, region, city, exact_address, worker_count, created_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                command.partyId(),
                command.name(),
                command.countryCode(),
                command.region(),
                command.city(),
                command.exactAddress(),
                command.workerCount(),
                Timestamp.from(now));
        return new FacilityView(
                id,
                command.partyId(),
                command.name(),
                command.countryCode(),
                command.region(),
                command.city(),
                command.exactAddress(),
                command.workerCount(),
                now);
    }

    @Override
    public PageResult<FacilityView> listFacilities(UUID brandId, boolean auditor, int page, int size) {
        String access = auditor
                ? ""
                : " join app.brand_party_access a on a.party_id=f.party_id where a.brand_id=? ";
        Object[] args = auditor
                ? new Object[] {size, (long) page * size}
                : new Object[] {brandId, size, (long) page * size};
        List<FacilityView> content = jdbc.query(
                """
                select f.id, f.party_id, f.name, f.country_code, f.region, f.city,
                       f.exact_address, f.worker_count, f.created_at
                from app.facilities f
                """
                        + access
                        + " order by f.created_at desc, f.id limit ? offset ?",
                facilityMapper(),
                args);
        Long total = auditor
                ? jdbc.queryForObject("select count(*) from app.facilities", Long.class)
                : jdbc.queryForObject(
                        """
                        select count(*) from app.facilities f
                        join app.brand_party_access a on a.party_id=f.party_id
                        where a.brand_id=?
                        """,
                        Long.class,
                        brandId);
        return new PageResult<>(content, page, size, total == null ? 0 : total);
    }

    @Override
    public ProductionLineView createProductionLine(UUID id, CreateProductionLine command) {
        jdbc.update(
                """
                insert into app.production_lines (id, facility_id, identifier, name, active)
                values (?, ?, ?, ?, true)
                """,
                id,
                command.facilityId(),
                command.identifier(),
                command.name());
        return new ProductionLineView(id, command.facilityId(), command.identifier(), command.name(), true);
    }

    @Override
    public PageResult<ProductionLineView> listProductionLines(UUID brandId, boolean auditor, int page, int size) {
        String access = auditor
                ? ""
                : """
                   join app.facilities f on f.id=l.facility_id
                   join app.brand_party_access a on a.party_id=f.party_id
                   where a.brand_id=?
                   """;
        Object[] args = auditor
                ? new Object[] {size, (long) page * size}
                : new Object[] {brandId, size, (long) page * size};
        List<ProductionLineView> content = jdbc.query(
                """
                select l.id, l.facility_id, l.identifier, l.name, l.active
                from app.production_lines l
                """
                        + access
                        + " order by l.identifier, l.id limit ? offset ?",
                (rs, row) -> new ProductionLineView(
                        rs.getObject("id", UUID.class),
                        rs.getObject("facility_id", UUID.class),
                        rs.getString("identifier"),
                        rs.getString("name"),
                        rs.getBoolean("active")),
                args);
        Long total = auditor
                ? jdbc.queryForObject("select count(*) from app.production_lines", Long.class)
                : jdbc.queryForObject(
                        """
                        select count(*) from app.production_lines l
                        join app.facilities f on f.id=l.facility_id
                        join app.brand_party_access a on a.party_id=f.party_id
                        where a.brand_id=?
                        """,
                        Long.class,
                        brandId);
        return new PageResult<>(content, page, size, total == null ? 0 : total);
    }

    @Override
    public void grantBrandAccess(UUID brandId, UUID partyId) {
        jdbc.update(
                """
                insert into app.brand_party_access (brand_id, party_id, relationship_code)
                values (?, ?, 'SUPPLY_CHAIN')
                on conflict (brand_id, party_id) do nothing
                """,
                brandId,
                partyId);
    }

    @Override
    public boolean canAccessParty(UUID brandId, boolean auditor, UUID partyId) {
        if (auditor) {
            return Boolean.TRUE.equals(
                    jdbc.queryForObject("select exists(select 1 from app.parties where id=?)", Boolean.class, partyId));
        }
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from app.brand_party_access where brand_id=? and party_id=?)",
                Boolean.class,
                brandId,
                partyId));
    }

    @Override
    public boolean canAccessFacility(UUID brandId, boolean auditor, UUID facilityId) {
        if (auditor) {
            return Boolean.TRUE.equals(jdbc.queryForObject(
                    "select exists(select 1 from app.facilities where id=?)", Boolean.class, facilityId));
        }
        return Boolean.TRUE.equals(jdbc.queryForObject(
                """
                select exists(
                    select 1 from app.facilities f
                    join app.brand_party_access a on a.party_id=f.party_id
                    where f.id=? and a.brand_id=?
                )
                """,
                Boolean.class,
                facilityId,
                brandId));
    }

    @Override
    public void insertLot(UUID brandId, LotDraft lot, Instant createdAt) {
        jdbc.update(
                """
                insert into app.lots
                    (id, brand_id, lot_code, lot_kind_code, owner_party_id, facility_id,
                     lifecycle_state_code, quantity, unit_code, mass_kg, piece_count,
                     unit_price, currency, material_attributes, created_at)
                values (?, ?, ?, ?, ?, ?, 'CREATED', ?, ?, ?, ?, ?, ?, ?::jsonb, ?)
                """,
                lot.id(),
                brandId,
                lot.lotCode(),
                lot.lotKindCode(),
                lot.ownerPartyId(),
                lot.facilityId(),
                lot.quantity(),
                lot.unitCode(),
                lot.massKg(),
                lot.pieceCount(),
                lot.unitPrice(),
                lot.currency(),
                json(lot.materialAttributes()),
                Timestamp.from(createdAt));
    }

    @Override
    public Optional<LotView> findLot(BrandScope scope, UUID lotId) {
        String sql = "select * from app.lots where id=?" + (scope.auditor() ? "" : " and brand_id=?");
        Object[] args = scope.auditor() ? new Object[] {lotId} : new Object[] {lotId, scope.brandId().orElseThrow()};
        return jdbc.query(sql, lotMapper(), args).stream().findFirst();
    }

    @Override
    public Optional<LotView> findLotByCode(BrandScope scope, String lotCode) {
        String sql = "select * from app.lots where lot_code=?" + (scope.auditor() ? "" : " and brand_id=?");
        Object[] args = scope.auditor()
                ? new Object[] {lotCode}
                : new Object[] {lotCode, scope.brandId().orElseThrow()};
        return jdbc.query(sql, lotMapper(), args).stream().findFirst();
    }

    @Override
    public PageResult<LotView> listLots(BrandScope scope, int page, int size) {
        return searchLots(scope, null, page, size);
    }

    @Override
    public PageResult<LotView> searchLots(BrandScope scope, String query, int page, int size) {
        StringBuilder where = new StringBuilder();
        List<Object> countArgs = new ArrayList<>();
        if (!scope.auditor()) {
            where.append(" where brand_id=?");
            countArgs.add(scope.brandId().orElseThrow());
        }
        if (query != null && !query.isBlank()) {
            where.append(where.isEmpty() ? " where " : " and ");
            where.append("(lower(lot_code) like lower(?) or lower(lot_kind_code) like lower(?) or lower(lifecycle_state_code) like lower(?))");
            String pattern = "%" + query.trim() + "%";
            countArgs.add(pattern);
            countArgs.add(pattern);
            countArgs.add(pattern);
        }
        Long total = jdbc.queryForObject(
                "select count(*) from app.lots" + where, Long.class, countArgs.toArray());
        List<Object> queryArgs = new ArrayList<>(countArgs);
        queryArgs.add(size);
        queryArgs.add((long) page * size);
        List<LotView> content = jdbc.query(
                "select * from app.lots" + where + " order by created_at desc, id limit ? offset ?",
                lotMapper(),
                queryArgs.toArray());
        return new PageResult<>(content, page, size, total == null ? 0 : total);
    }

    @Override
    public void lockLots(List<UUID> sortedLotIds) {
        if (sortedLotIds.isEmpty()) {
            return;
        }
        jdbc.queryForList(
                "select id from app.lots where id=any(?) order by id for update",
                UUID.class,
                JdbcSupport.uuidArray(sortedLotIds));
    }

    @Override
    public boolean isReachable(UUID brandId, UUID startLotId, UUID targetLotId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                """
                with recursive walk(lot_id, visited) as (
                    select ?::uuid, array[?::uuid]
                    union all
                    select e.child_lot_id, w.visited || e.child_lot_id
                    from walk w
                    join app.lot_edges e on e.parent_lot_id=w.lot_id and e.brand_id=?
                    where not e.child_lot_id = any(w.visited)
                )
                select exists(select 1 from walk where lot_id=?)
                """,
                Boolean.class,
                startLotId,
                startLotId,
                brandId,
                targetLotId));
    }

    @Override
    public String insertEvent(
            UUID eventId,
            UUID brandId,
            String eventType,
            String processStep,
            Instant occurredAt,
            UUID facilityId,
            UUID productionLineId,
            UUID actorId,
            UUID correctionOf,
            String canonicalPayload) {
        return jdbc.queryForObject(
                """
                insert into app.lot_events
                    (id, brand_id, event_type_code, process_step_code, occurred_at, recorded_at,
                     facility_id, production_line_id, actor_id, correction_of_event_id,
                     canonical_payload, event_status)
                values (?, ?, ?, ?, ?, now(), ?, ?, ?, ?, ?::jsonb, 'RECORDED')
                returning canonical_payload::text
                """,
                String.class,
                eventId,
                brandId,
                eventType,
                processStep,
                Timestamp.from(occurredAt),
                facilityId,
                productionLineId,
                actorId,
                correctionOf,
                canonicalPayload);
    }

    @Override
    public void insertLinks(UUID eventId, Collection<LotLink> links) {
        if (links.isEmpty()) {
            return;
        }
        List<LotLink> batch = List.copyOf(links);
        jdbc.batchUpdate(
                """
                insert into app.event_lot_links
                    (event_id, lot_id, role, quantity, unit_code, mass_kg, piece_count)
                values (?, ?, ?, ?, ?, ?, ?)
                """,
                batch,
                batch.size(),
                (ps, link) -> {
                    ps.setObject(1, eventId);
                    ps.setObject(2, link.lotId());
                    ps.setString(3, link.role());
                    ps.setBigDecimal(4, link.quantity());
                    ps.setString(5, link.unitCode());
                    ps.setBigDecimal(6, link.massKg());
                    ps.setObject(7, link.pieceCount());
                });
    }

    @Override
    public void insertEdges(UUID eventId, UUID brandId, Collection<Edge> edges, Instant createdAt) {
        if (edges.isEmpty()) {
            return;
        }
        List<Edge> batch = List.copyOf(edges);
        Timestamp createdTs = Timestamp.from(createdAt);
        jdbc.batchUpdate(
                """
                insert into app.lot_edges
                    (brand_id, event_id, parent_lot_id, child_lot_id, transferred_quantity,
                     unit_code, transferred_mass_kg, transferred_piece_count, allocation_ratio, created_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                batch,
                batch.size(),
                (ps, edge) -> {
                    ps.setObject(1, brandId);
                    ps.setObject(2, eventId);
                    ps.setObject(3, edge.parentLotId());
                    ps.setObject(4, edge.childLotId());
                    ps.setBigDecimal(5, edge.transferredQuantity());
                    ps.setString(6, edge.unitCode());
                    ps.setBigDecimal(7, edge.transferredMassKg());
                    ps.setObject(8, edge.transferredPieceCount());
                    ps.setBigDecimal(9, edge.allocationRatio());
                    ps.setTimestamp(10, createdTs);
                });
    }

    @Override
    public String lotState(UUID lotId) {
        return jdbc.queryForObject("select lifecycle_state_code from app.lots where id=?", String.class, lotId);
    }

    @Override
    public void updateLotState(UUID lotId, String state) {
        jdbc.update("update app.lots set lifecycle_state_code=? where id=?", state, lotId);
    }

    @Override
    public Optional<ChainEntry> latestChainEntryForUpdate(UUID lotId) {
        return jdbc.query(
                        """
                        select c.lot_id, c.sequence_no, c.event_id, c.previous_hash, c.event_hash,
                               e.event_type_code, e.occurred_at, e.canonical_payload::text canonical_payload
                        from app.lot_event_chain c
                        join app.lot_events e on e.id=c.event_id
                        where c.lot_id=?
                        order by c.sequence_no desc limit 1
                        for update of c
                        """,
                        chainMapper(),
                        lotId)
                .stream()
                .findFirst();
    }

    @Override
    public void appendChain(UUID lotId, long sequence, UUID eventId, byte[] previousHash, byte[] eventHash) {
        jdbc.update(
                """
                insert into app.lot_event_chain
                    (lot_id, sequence_no, event_id, previous_hash, event_hash)
                values (?, ?, ?, ?, ?)
                """,
                lotId,
                sequence,
                eventId,
                previousHash,
                eventHash);
    }

    @Override
    public List<ChainEntry> chain(UUID lotId) {
        return jdbc.query(
                """
                select c.lot_id, c.sequence_no, c.event_id, c.previous_hash, c.event_hash,
                       e.event_type_code, e.occurred_at, e.canonical_payload::text canonical_payload
                from app.lot_event_chain c
                join app.lot_events e on e.id=c.event_id
                where c.lot_id=? order by c.sequence_no
                """,
                chainMapper(),
                lotId);
    }

    @Override
    public Map<UUID, List<ChainEntry>> chains(Collection<UUID> lotIds) {
        if (lotIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<ChainEntry>> grouped = new LinkedHashMap<>();
        jdbc.query(
                        """
                        select c.lot_id, c.sequence_no, c.event_id, c.previous_hash, c.event_hash,
                               e.event_type_code, e.occurred_at, e.canonical_payload::text canonical_payload
                        from app.lot_event_chain c
                        join app.lot_events e on e.id=c.event_id
                        where c.lot_id=any(?)
                        order by c.lot_id, c.sequence_no
                        """,
                        chainMapper(),
                        JdbcSupport.uuidArray(lotIds))
                .forEach(entry -> grouped.computeIfAbsent(entry.lotId(), ignored -> new ArrayList<>()).add(entry));
        return grouped;
    }

    @Override
    public Set<UUID> upstreamLots(UUID brandId, UUID lotId) {
        return new HashSet<>(jdbc.queryForList(
                """
                with recursive upstream(lot_id, visited) as (
                    select ?::uuid, array[?::uuid]
                    union all
                    select e.parent_lot_id, u.visited || e.parent_lot_id
                    from upstream u
                    join app.lot_edges e on e.child_lot_id=u.lot_id and e.brand_id=?
                    where not e.parent_lot_id=any(u.visited)
                )
                select distinct lot_id from upstream where lot_id<>?
                """,
                UUID.class,
                lotId,
                lotId,
                brandId,
                lotId));
    }

    @Override
    public UUID brandOfLot(UUID lotId) {
        try {
            return jdbc.queryForObject("select brand_id from app.lots where id=?", UUID.class, lotId);
        } catch (EmptyResultDataAccessException exception) {
            throw new ResourceNotFoundException("Lot was not found");
        }
    }

    @Override
    public Map<UUID, UUID> brandsOfLots(Collection<UUID> lotIds) {
        if (lotIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UUID> brands = new HashMap<>();
        jdbc.query(
                "select id, brand_id from app.lots where id=any(?)",
                rs -> {
                    brands.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class));
                },
                JdbcSupport.uuidArray(lotIds));
        return brands;
    }

    @Override
    public boolean brandHasAccess(String username, UUID brandId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                """
                select exists(
                    select 1 from app.app_users u
                    join app.user_brand_memberships m on m.user_id=u.id
                    where lower(u.username)=lower(?) and m.brand_id=?
                )
                """,
                Boolean.class,
                username,
                brandId));
    }

    @Override
    public List<UUID> brandIdsForUser(String username) {
        return jdbc.queryForList(
                """
                select m.brand_id from app.user_brand_memberships m
                join app.app_users u on u.id=m.user_id
                where lower(u.username)=lower(?)
                order by m.created_at, m.brand_id
                """,
                UUID.class,
                username);
    }

    @Override
    public Map<UUID, String> lotCodes(Collection<UUID> lotIds) {
        if (lotIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> codes = new HashMap<>();
        jdbc.query(
                "select id, lot_code from app.lots where id=any(?)",
                rs -> {
                    codes.put(rs.getObject(1, UUID.class), rs.getString(2));
                },
                JdbcSupport.uuidArray(lotIds));
        return codes;
    }

    @Override
    public Map<UUID, String> eventProcessSteps(Collection<UUID> eventIds) {
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> steps = new HashMap<>();
        jdbc.query(
                "select id, coalesce(process_step_code, event_type_code) from app.lot_events where id=any(?)",
                rs -> {
                    steps.put(rs.getObject(1, UUID.class), rs.getString(2));
                },
                JdbcSupport.uuidArray(eventIds));
        return steps;
    }

    private RowMapper<PartyView> partyMapper() {
        return (rs, row) -> new PartyView(
                rs.getObject("id", UUID.class),
                rs.getString("party_type_code"),
                rs.getString("legal_name"),
                rs.getString("public_display_name"),
                rs.getString("country_code"),
                rs.getString("external_identifier"),
                rs.getTimestamp("created_at").toInstant());
    }

    private RowMapper<FacilityView> facilityMapper() {
        return (rs, row) -> new FacilityView(
                rs.getObject("id", UUID.class),
                rs.getObject("party_id", UUID.class),
                rs.getString("name"),
                rs.getString("country_code"),
                rs.getString("region"),
                rs.getString("city"),
                rs.getString("exact_address"),
                (Integer) rs.getObject("worker_count"),
                rs.getTimestamp("created_at").toInstant());
    }

    private RowMapper<LotView> lotMapper() {
        return (rs, row) -> JdbcSupport.mapLot(rs, objectMapper);
    }

    private RowMapper<ChainEntry> chainMapper() {
        return (rs, row) -> JdbcSupport.mapChainEntry(rs);
    }

    private String json(Object value) {
        return JdbcSupport.toJson(objectMapper, value);
    }
}
