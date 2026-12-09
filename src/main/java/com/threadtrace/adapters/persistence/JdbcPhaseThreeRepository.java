package com.threadtrace.adapters.persistence;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.phase3.PhaseThreeModels.*;
import com.threadtrace.application.phase3.PhaseThreeRepository;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JdbcPhaseThreeRepository implements PhaseThreeRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public JdbcPhaseThreeRepository(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override
    public Optional<ProcessRule> activeRule(String step, Instant at) {
        return jdbc.query(
                        """
                        select process_step_code, allowed_loss_ratio, enforcement_mode, allocation_method
                        from app.config_process_rules
                        where process_step_code=? and valid_from<=? and (valid_to is null or valid_to>?)
                        order by valid_from desc limit 1
                        """,
                        (rs, row) -> new ProcessRule(
                                rs.getString(1), rs.getBigDecimal(2), rs.getString(3), rs.getString(4)),
                        step,
                        Timestamp.from(at),
                        Timestamp.from(at))
                .stream()
                .findFirst();
    }

    @Override
    public void addFinding(
            UUID brandId, UUID lotId, UUID eventId, String type, String severity, Object details) {
        jdbc.update(
                """
                insert into app.quality_findings
                    (id,brand_id,lot_id,event_id,finding_type_code,severity,status,details,detected_at)
                values (?,?,?,?,?,?,'OPEN',?::jsonb,now())
                """,
                UUID.randomUUID(), brandId, lotId, eventId, type, severity, json(details));
    }

    @Override
    public List<TracePath> trace(UUID brandId, UUID lotId, boolean forward, int maxDepth) {
        String firstJoin = forward ? "e.parent_lot_id=?" : "e.child_lot_id=?";
        String nextJoin = forward ? "e.parent_lot_id=t.current_lot" : "e.child_lot_id=t.current_lot";
        String nextLot = forward ? "e.child_lot_id" : "e.parent_lot_id";
        return jdbc.query(
                """
                with recursive trace(current_lot, lot_path, edge_path, event_path, depth) as (
                    select %s, array[?::uuid,%s], array[e.id], array[e.event_id], 1
                    from app.lot_edges e where e.brand_id=? and %s
                    union all
                    select %s, t.lot_path || %s, t.edge_path || e.id,
                           t.event_path || e.event_id, t.depth+1
                    from trace t join app.lot_edges e on e.brand_id=? and %s
                    where t.depth<? and not %s=any(t.lot_path)
                )
                select lot_path,edge_path,event_path,depth from trace
                order by depth,edge_path
                """.formatted(nextLot, nextLot, firstJoin, nextLot, nextLot, nextJoin, nextLot),
                (rs, row) -> new TracePath(
                        uuidList(rs.getArray("lot_path")),
                        longList(rs.getArray("edge_path")),
                        uuidList(rs.getArray("event_path")),
                        rs.getInt("depth")),
                lotId, brandId, lotId, brandId, maxDepth);
    }

    @Override
    public List<ClaimLedgerRow> claims(Collection<UUID> lotIds) {
        List<ClaimLedgerRow> rows = new ArrayList<>();
        lotIds.forEach(id -> rows.addAll(jdbc.query(
                """
                select distinct on (lot_id,claim_type_code,provenance_lot_id,certificate_id)
                       lot_id,claim_type_code,provenance_lot_id,certificate_id,quantity,
                       unit_code,valid_until,calculation_version,eligible
                from app.lot_claim_ledger where lot_id=?
                order by lot_id,claim_type_code,provenance_lot_id,certificate_id,
                         calculation_version desc
                """,
                (rs, row) -> new ClaimLedgerRow(
                        rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getObject(4, UUID.class), rs.getBigDecimal(5), rs.getString(6),
                        rs.getObject(7, LocalDate.class), rs.getLong(8), rs.getBoolean(9)),
                id)));
        return rows;
    }

    @Override
    public void insertClaim(ClaimLedgerRow row) {
        jdbc.update(
                """
                insert into app.lot_claim_ledger
                    (lot_id,claim_type_code,provenance_lot_id,certificate_id,quantity,
                     unit_code,valid_until,calculation_version,eligible)
                values (?,?,?,?,?,?,?,?,?)
                on conflict (lot_id,claim_type_code,provenance_lot_id,certificate_id,calculation_version)
                do update set quantity=excluded.quantity,eligible=excluded.eligible
                """,
                row.lotId(), row.claimType(), row.provenanceLotId(), row.certificateId(),
                row.quantity(), row.unitCode(), row.validUntil(), row.version(), row.eligible());
    }

    @Override
    public void invalidateClaims(UUID certificateId) {
        jdbc.update("update app.lot_claim_ledger set eligible=false where certificate_id=?", certificateId);
    }

    @Override
    public boolean certificateSupportsClaim(String certificateType, String claimType) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                """
                select exists(
                    select 1 from app.config_certificate_types
                    where code=? and active and ?=any(supported_claim_codes)
                )
                """,
                Boolean.class,
                certificateType,
                claimType));
    }

    @Override
    public List<ImpactRow> impacts(Collection<UUID> lotIds) {
        List<ImpactRow> rows = new ArrayList<>();
        lotIds.forEach(id -> rows.addAll(jdbc.query(
                """
                select distinct on (lot_id,impact_type_code,provenance_event_id)
                       lot_id,impact_type_code,provenance_event_id,amount,unit_code,calculation_version
                from app.lot_impact_ledger where lot_id=?
                order by lot_id,impact_type_code,provenance_event_id,calculation_version desc
                """,
                (rs, row) -> new ImpactRow(
                        rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getBigDecimal(4), rs.getString(5), rs.getLong(6)),
                id)));
        return rows;
    }

    @Override
    public void insertImpact(ImpactRow row) {
        jdbc.update(
                """
                insert into app.lot_impact_ledger
                    (lot_id,impact_type_code,provenance_event_id,amount,unit_code,calculation_version)
                values (?,?,?,?,?,?)
                on conflict (lot_id,impact_type_code,provenance_event_id,calculation_version)
                do update set amount=excluded.amount
                """,
                row.lotId(), row.impactType(), row.provenanceEventId(), row.amount(), row.unitCode(), row.version());
    }

    @Override
    public void insertProcessImpact(UUID eventId, EmissionFactor factor, BigDecimal amount, Object inputs) {
        jdbc.update(
                """
                insert into app.process_impacts
                    (id,event_id,impact_type_code,amount,unit_code,factor_id,calculation_inputs)
                values (?,?,?,?,?,?,?::jsonb)
                """,
                UUID.randomUUID(),
                eventId,
                factor.impactType(),
                amount,
                factor.numeratorUnit(),
                factor.id(),
                json(inputs));
    }

    @Override
    public List<EmissionFactor> factors(String step, Instant at) {
        return jdbc.query(
                """
                select distinct on (factor_code,region_code)
                       id,process_step_code,factor_code,impact_type_code,value,numerator_unit,
                       denominator_unit,region_code
                from app.config_emission_factors
                where process_step_code=? and valid_from<=?::date
                  and (valid_to is null or valid_to>=?::date)
                order by factor_code,region_code,valid_from desc
                """,
                (rs, row) -> new EmissionFactor(
                        rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getBigDecimal(5), rs.getString(6), rs.getString(7), rs.getString(8)),
                step, Timestamp.from(at), Timestamp.from(at));
    }

    @Override
    public boolean reachesRegisteredSource(UUID brandId, UUID lotId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                """
                with recursive up(id,visited) as (
                    select ?::uuid,array[?::uuid]
                    union all
                    select e.parent_lot_id,u.visited||e.parent_lot_id
                    from up u join app.lot_edges e on e.child_lot_id=u.id and e.brand_id=?
                    where not e.parent_lot_id=any(u.visited)
                )
                select exists(
                    select 1 from up
                    join app.lots l on l.id=up.id
                    join app.parties p on p.id=l.owner_party_id
                    join app.event_lot_links el on el.lot_id=l.id and el.role='OUTPUT'
                    join app.lot_events ev on ev.id=el.event_id and ev.event_type_code='RECEIVE'
                    where p.party_type_code in ('SPINNING_MILL','FABRIC_MILL','TRIMS_SUPPLIER')
                )
                """,
                Boolean.class, lotId, lotId, brandId));
    }

    @Override
    public PageResult<QualityFinding> findings(
            BrandScope scope, String type, String severity, int page, int size) {
        StringBuilder where = new StringBuilder(" where status='OPEN'");
        List<Object> args = new ArrayList<>();
        if (!scope.auditor()) { where.append(" and brand_id=?"); args.add(scope.brandId().orElseThrow()); }
        if (type != null) { where.append(" and finding_type_code=?"); args.add(type); }
        if (severity != null) { where.append(" and severity=?"); args.add(severity); }
        Long total = jdbc.queryForObject("select count(*) from app.quality_findings" + where, Long.class, args.toArray());
        args.add(size); args.add((long) page * size);
        List<QualityFinding> content = jdbc.query(
                "select * from app.quality_findings" + where + " order by detected_at desc limit ? offset ?",
                (rs, row) -> finding(rs), args.toArray());
        return new PageResult<>(content, page, size, total == null ? 0 : total);
    }

    @Override
    public UUID insertCertificate(
            UUID brandId, String type, String issuer, String number, LocalDate from, LocalDate to,
            String key, String sha, Object metadata, UUID partyId, UUID lotId) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                insert into app.certificates
                    (id,brand_id,certificate_type_code,issuer,certificate_number,valid_from,
                     valid_to,document_key,document_sha256,status,metadata,created_at)
                values (?,?,?,?,?,?,?,?,?,'ACTIVE',?::jsonb,now())
                """,
                id,brandId,type,issuer,number,from,to,key,sha,json(metadata));
        jdbc.update(
                """
                insert into app.certificate_scopes
                    (id,certificate_id,party_id,lot_id,scope_attributes)
                values (?,?,?,?, '{}'::jsonb)
                """,
                UUID.randomUUID(),id,partyId,lotId);
        return id;
    }

    @Override
    public PageResult<CertificateView> certificates(BrandScope scope, int page, int size) {
        String where = scope.auditor() ? "" : " where c.brand_id=?";
        Object[] args = scope.auditor()
                ? new Object[]{size,(long)page*size}
                : new Object[]{scope.brandId().orElseThrow(),size,(long)page*size};
        List<CertificateView> content = jdbc.query(
                """
                select c.*,s.party_id,s.lot_id from app.certificates c
                join app.certificate_scopes s on s.certificate_id=c.id
                """ + where + " order by c.valid_to,c.id limit ? offset ?", this::certificate, args);
        Long total = scope.auditor()
                ? jdbc.queryForObject("select count(*) from app.certificates",Long.class)
                : jdbc.queryForObject("select count(*) from app.certificates where brand_id=?",Long.class,scope.brandId().orElseThrow());
        return new PageResult<>(content,page,size,total==null?0:total);
    }

    @Override
    public CertificateView certificate(BrandScope scope, UUID id) {
        String scoped = scope.auditor() ? "" : " and c.brand_id=?";
        Object[] args = scope.auditor()?new Object[]{id}:new Object[]{id,scope.brandId().orElseThrow()};
        return jdbc.query(
                """
                select c.*,s.party_id,s.lot_id from app.certificates c
                join app.certificate_scopes s on s.certificate_id=c.id where c.id=?
                """+scoped,this::certificate,args).stream().findFirst()
                .orElseThrow(()->new ResourceNotFoundException("Certificate was not found"));
    }

    @Override
    public List<CertificateView> certificatesDue(LocalDate through) {
        return jdbc.query(
                """
                select c.*,s.party_id,s.lot_id from app.certificates c
                join app.certificate_scopes s on s.certificate_id=c.id
                where c.status='ACTIVE' and c.valid_to<=?
                """,this::certificate,through);
    }

    @Override public void markCertificateExpired(UUID id) { jdbc.update("update app.certificates set status='EXPIRED' where id=?",id); }
    @Override public void addExpiryAlert(UUID id,String type) {
        jdbc.update("insert into app.expiry_alerts(id,certificate_id,alert_type,detected_at) values (?,?,?,now()) on conflict do nothing",UUID.randomUUID(),id,type);
    }

    @Override
    public PageResult<ExpiryAlert> alerts(BrandScope scope,int page,int size) {
        String where=scope.auditor()?"":" where c.brand_id=?";
        Object[] args=scope.auditor()?new Object[]{size,(long)page*size}:new Object[]{scope.brandId().orElseThrow(),size,(long)page*size};
        List<ExpiryAlert> content=jdbc.query(
                "select a.* from app.expiry_alerts a join app.certificates c on c.id=a.certificate_id"+where+" order by a.detected_at desc limit ? offset ?",
                (rs,row)->new ExpiryAlert(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getTimestamp(4).toInstant()),args);
        Long total=scope.auditor()
                ?jdbc.queryForObject("select count(*) from app.expiry_alerts",Long.class)
                :jdbc.queryForObject(
                        "select count(*) from app.expiry_alerts a join app.certificates c on c.id=a.certificate_id where c.brand_id=?",
                        Long.class,scope.brandId().orElseThrow());
        return new PageResult<>(content,page,size,total==null?0:total);
    }

    @Override public void createCertificateType(String code,String name,List<String> claims) {
        jdbc.update("insert into app.config_certificate_types(code,display_name,supported_claim_codes) values (?,?,?)",code,name,claims.toArray(String[]::new));
    }
    @Override public void createClaimType(String code,String name,String label) {
        jdbc.update("insert into app.config_claim_types(code,display_name,public_label) values (?,?,?)",code,name,label);
    }
    @Override public void createProcessStep(String code,String name,int sequence) {
        jdbc.update("insert into app.config_process_steps(code,display_name,sequence_hint) values (?,?,?)",code,name,sequence);
    }
    @Override public UUID createFactor(EmissionFactor f,LocalDate from) {
        UUID id=f.id()==null?UUID.randomUUID():f.id();
        jdbc.update("""
            insert into app.config_emission_factors
            (id,process_step_code,factor_code,impact_type_code,value,numerator_unit,denominator_unit,valid_from,region_code)
            values (?,?,?,?,?,?,?,?,?)
            """,id,f.processStep(),f.code(),f.impactType(),f.value(),f.numeratorUnit(),f.denominatorUnit(),from,f.regionCode());
        return id;
    }
    @Override public UUID createRule(ProcessRule r,String code,Instant from) {
        UUID id=UUID.randomUUID();
        jdbc.update("""
            insert into app.config_process_rules
            (id,process_step_code,rule_code,allowed_loss_ratio,enforcement_mode,allocation_method,valid_from)
            values (?,?,?,?,?,?,?)
            """,id,r.processStepCode(),code,r.allowedLossRatio(),r.enforcementMode(),r.allocationMethod(),Timestamp.from(from));
        return id;
    }

    private QualityFinding finding(ResultSet rs)throws java.sql.SQLException {
        return new QualityFinding(rs.getObject("id",UUID.class),rs.getObject("brand_id",UUID.class),
                rs.getObject("lot_id",UUID.class),rs.getObject("event_id",UUID.class),
                rs.getString("finding_type_code"),rs.getString("severity"),rs.getString("status"),
                map(rs.getString("details")),rs.getTimestamp("detected_at").toInstant());
    }
    private CertificateView certificate(ResultSet rs,int row)throws java.sql.SQLException {
        return new CertificateView(rs.getObject("id",UUID.class),rs.getObject("brand_id",UUID.class),
                rs.getString("certificate_type_code"),rs.getString("issuer"),rs.getString("certificate_number"),
                rs.getObject("valid_from",LocalDate.class),rs.getObject("valid_to",LocalDate.class),
                rs.getString("document_key"),rs.getString("document_sha256"),rs.getString("status"),
                rs.getObject("party_id",UUID.class),rs.getObject("lot_id",UUID.class));
    }
    private List<UUID> uuidList(Array a)throws java.sql.SQLException {
        Object[] values=(Object[])a.getArray(); List<UUID> out=new ArrayList<>();
        for(Object v:values) out.add(v instanceof UUID u?u:UUID.fromString(v.toString())); return out;
    }
    private List<Long> longList(Array a)throws java.sql.SQLException {
        Object[] values=(Object[])a.getArray(); List<Long> out=new ArrayList<>();
        for(Object v:values) out.add(((Number)v).longValue()); return out;
    }
    private String json(Object value){try{return mapper.writeValueAsString(value);}catch(Exception e){throw new IllegalArgumentException(e);}}
    private Map<String,Object> map(String value){try{return mapper.readValue(value,new TypeReference<>(){});}catch(Exception e){throw new IllegalStateException(e);}}
}
