package com.threadtrace.adapters.persistence;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.imports.ImportModels.ImportJobView;
import com.threadtrace.application.imports.ImportModels.ImportRejectionView;
import com.threadtrace.application.imports.ImportRepository;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JdbcImportRepository implements ImportRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public JdbcImportRepository(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override
    public void createJob(ImportJobView job) {
        jdbc.update(
                """
                insert into app.import_jobs
                    (id, brand_id, source_type_code, original_filename, original_document_key,
                     status, total_rows, accepted_rows, rejected_rows, submitted_by, submitted_at, summary)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                """,
                job.id(),
                job.brandId(),
                job.sourceTypeCode(),
                job.originalFilename(),
                job.originalDocumentKey(),
                job.status(),
                job.totalRows(),
                job.acceptedRows(),
                job.rejectedRows(),
                job.submittedBy(),
                Timestamp.from(job.submittedAt()),
                json(job.summary()));
    }

    @Override
    public void completeJob(
            UUID jobId,
            String status,
            int totalRows,
            int acceptedRows,
            int rejectedRows,
            Instant completedAt,
            Map<String, Object> summary) {
        jdbc.update(
                """
                update app.import_jobs
                set status=?, total_rows=?, accepted_rows=?, rejected_rows=?, completed_at=?, summary=?::jsonb
                where id=?
                """,
                status,
                totalRows,
                acceptedRows,
                rejectedRows,
                Timestamp.from(completedAt),
                json(summary),
                jobId);
    }

    @Override
    public void insertRejections(UUID jobId, List<ImportRejectionView> rejections) {
        for (ImportRejectionView rejection : rejections) {
            jdbc.update(
                    """
                    insert into app.import_rejections
                        (id, import_job_id, row_number, field_name, error_code, rejected_value, message, raw_row)
                    values (?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                    """,
                    rejection.id(),
                    jobId,
                    rejection.rowNumber(),
                    rejection.fieldName(),
                    rejection.errorCode(),
                    rejection.rejectedValue(),
                    rejection.message(),
                    json(rejection.rawRow()));
        }
    }

    @Override
    public Optional<ImportJobView> findJob(BrandScope scope, UUID jobId) {
        String scoped = scope.auditor() ? "" : " and brand_id=?";
        Object[] args = scope.auditor()
                ? new Object[] {jobId}
                : new Object[] {jobId, scope.brandId().orElseThrow()};
        return jdbc.query("select * from app.import_jobs where id=?" + scoped, this::job, args)
                .stream()
                .findFirst();
    }

    @Override
    public PageResult<ImportJobView> listJobs(BrandScope scope, int page, int size) {
        String where = scope.auditor() ? "" : " where brand_id=?";
        Object[] args = scope.auditor()
                ? new Object[] {size, (long) page * size}
                : new Object[] {scope.brandId().orElseThrow(), size, (long) page * size};
        List<ImportJobView> content = jdbc.query(
                "select * from app.import_jobs" + where + " order by submitted_at desc, id limit ? offset ?",
                this::job,
                args);
        Long total = scope.auditor()
                ? jdbc.queryForObject("select count(*) from app.import_jobs", Long.class)
                : jdbc.queryForObject(
                        "select count(*) from app.import_jobs where brand_id=?",
                        Long.class,
                        scope.brandId().orElseThrow());
        return new PageResult<>(content, page, size, total == null ? 0 : total);
    }

    @Override
    public PageResult<ImportRejectionView> listRejections(BrandScope scope, UUID jobId, int page, int size) {
        if (findJob(scope, jobId).isEmpty()) {
            throw new ResourceNotFoundException("Import job was not found");
        }
        Long total = jdbc.queryForObject(
                "select count(*) from app.import_rejections where import_job_id=?",
                Long.class,
                jobId);
        List<ImportRejectionView> content = jdbc.query(
                """
                select * from app.import_rejections
                where import_job_id=?
                order by row_number, id
                limit ? offset ?
                """,
                this::rejection,
                jobId,
                size,
                (long) page * size);
        return new PageResult<>(content, page, size, total == null ? 0 : total);
    }

    @Override
    public List<ImportRejectionView> allRejections(BrandScope scope, UUID jobId) {
        if (findJob(scope, jobId).isEmpty()) {
            throw new ResourceNotFoundException("Import job was not found");
        }
        return jdbc.query(
                """
                select * from app.import_rejections
                where import_job_id=?
                order by row_number, id
                """,
                this::rejection,
                jobId);
    }

    @Override
    public Optional<LotView> findLotByCode(UUID brandId, String lotCode) {
        return jdbc.query(
                        "select * from app.lots where brand_id=? and lot_code=?",
                        this::lot,
                        brandId,
                        lotCode)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<UUID> resolveFacilityId(UUID brandId, String identifier) {
        UUID parsedUuid = tryParseUuid(identifier);
        if (parsedUuid != null) {
            return jdbc.queryForList(
                            """
                            select f.id from app.facilities f
                            join app.brand_party_access a on a.party_id=f.party_id
                            where f.id=? and a.brand_id=?
                            """,
                            UUID.class,
                            parsedUuid,
                            brandId)
                    .stream()
                    .findFirst();
        }
        return jdbc.queryForList(
                        """
                        select f.id from app.facilities f
                        join app.brand_party_access a on a.party_id=f.party_id
                        where lower(f.name)=lower(?) and a.brand_id=?
                        order by f.created_at, f.id limit 1
                        """,
                        UUID.class,
                        identifier,
                        brandId)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<UUID> resolveProductionLineId(UUID brandId, UUID facilityId, String lineIdentifier) {
        UUID parsedUuid = tryParseUuid(lineIdentifier);
        if (parsedUuid != null) {
            return jdbc.queryForList(
                            """
                            select l.id from app.production_lines l
                            join app.facilities f on f.id=l.facility_id
                            join app.brand_party_access a on a.party_id=f.party_id
                            where l.id=? and a.brand_id=? and (?::uuid is null or f.id=?)
                            """,
                            UUID.class,
                            parsedUuid,
                            brandId,
                            facilityId,
                            facilityId)
                    .stream()
                    .findFirst();
        }
        return jdbc.queryForList(
                        """
                        select l.id from app.production_lines l
                        join app.facilities f on f.id=l.facility_id
                        join app.brand_party_access a on a.party_id=f.party_id
                        where lower(l.identifier)=lower(?) and a.brand_id=? and (?::uuid is null or f.id=?)
                        order by l.id limit 1
                        """,
                        UUID.class,
                        lineIdentifier,
                        brandId,
                        facilityId,
                        facilityId)
                .stream()
                .findFirst();
    }

    @Override
    public void upsertShipmentLot(
            UUID brandId,
            String shipmentCode,
            UUID lotId,
            BigDecimal quantity,
            String unitCode,
            BigDecimal massKg,
            Integer pieceCount,
            String destinationCountry,
            String buyerReference,
            Instant shippedAt) {
        UUID shipmentId = jdbc.queryForList(
                        "select id from app.shipments where brand_id=? and shipment_code=?",
                        UUID.class,
                        brandId,
                        shipmentCode)
                .stream()
                .findFirst()
                .orElse(null);
        if (shipmentId == null) {
            shipmentId = UUID.randomUUID();
            jdbc.update(
                    """
                    insert into app.shipments
                        (id, brand_id, shipment_code, buyer_reference, destination_country, shipped_at, metadata)
                    values (?, ?, ?, ?, ?, ?, '{}'::jsonb)
                    on conflict (brand_id, shipment_code) do nothing
                    """,
                    shipmentId,
                    brandId,
                    shipmentCode,
                    buyerReference,
                    destinationCountry,
                    shippedAt == null ? null : Timestamp.from(shippedAt));
            shipmentId = jdbc.queryForObject(
                    "select id from app.shipments where brand_id=? and shipment_code=?",
                    UUID.class,
                    brandId,
                    shipmentCode);
        }
        jdbc.update(
                """
                insert into app.shipment_lots
                    (shipment_id, lot_id, quantity, unit_code, mass_kg, piece_count)
                values (?, ?, ?, ?, ?, ?)
                on conflict (shipment_id, lot_id) do update
                set quantity=excluded.quantity,
                    unit_code=excluded.unit_code,
                    mass_kg=excluded.mass_kg,
                    piece_count=excluded.piece_count
                """,
                shipmentId,
                lotId,
                quantity,
                unitCode,
                massKg,
                pieceCount);
    }

    private ImportJobView job(ResultSet rs, int row) throws SQLException {
        Timestamp completed = rs.getTimestamp("completed_at");
        return new ImportJobView(
                rs.getObject("id", UUID.class),
                rs.getObject("brand_id", UUID.class),
                rs.getString("source_type_code"),
                rs.getString("original_filename"),
                rs.getString("original_document_key"),
                rs.getString("status"),
                rs.getInt("total_rows"),
                rs.getInt("accepted_rows"),
                rs.getInt("rejected_rows"),
                rs.getObject("submitted_by", UUID.class),
                rs.getTimestamp("submitted_at").toInstant(),
                completed == null ? null : completed.toInstant(),
                readMap(rs.getString("summary")));
    }

    private ImportRejectionView rejection(ResultSet rs, int row) throws SQLException {
        return new ImportRejectionView(
                rs.getObject("id", UUID.class),
                rs.getObject("import_job_id", UUID.class),
                rs.getInt("row_number"),
                rs.getString("field_name"),
                rs.getString("error_code"),
                rs.getString("rejected_value"),
                rs.getString("message"),
                readMap(rs.getString("raw_row")));
    }

    private LotView lot(ResultSet rs, int row) throws SQLException {
        return new LotView(
                rs.getObject("id", UUID.class),
                rs.getObject("brand_id", UUID.class),
                rs.getString("lot_code"),
                rs.getString("lot_kind_code"),
                rs.getObject("owner_party_id", UUID.class),
                rs.getObject("facility_id", UUID.class),
                rs.getString("lifecycle_state_code"),
                rs.getBigDecimal("quantity"),
                rs.getString("unit_code"),
                rs.getBigDecimal("mass_kg"),
                (Integer) rs.getObject("piece_count"),
                rs.getBigDecimal("unit_price"),
                rs.getString("currency"),
                readMap(rs.getString("material_attributes")),
                rs.getTimestamp("created_at").toInstant());
    }

    private UUID tryParseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Unable to serialize JSON", exception);
        }
    }

    private Map<String, Object> readMap(String value) {
        try {
            return mapper.readValue(value, new TypeReference<>() {});
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to read stored JSON", exception);
        }
    }
}
