package com.threadtrace.adapters.persistence;

import com.threadtrace.application.phase3.PhaseThreeModels.CertificateView;
import com.threadtrace.application.portal.PortalModels.CertificateDashboardRow;
import com.threadtrace.application.portal.PortalModels.ExpiryBuckets;
import com.threadtrace.application.portal.PortalQueryRepository;
import com.threadtrace.application.shared.PageResult;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPortalQueryRepository implements PortalQueryRepository {
    private final JdbcTemplate jdbc;

    public JdbcPortalQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<UUID> findShipmentIdByPassportCode(String passportCode) {
        return jdbc.queryForList(
                        "select shipment_id from app.passports where passport_code=?",
                        UUID.class,
                        passportCode)
                .stream()
                .findFirst();
    }

    @Override
    public ExpiryBuckets expiryBuckets(LocalDate today) {
        return jdbc.queryForObject(
                """
                select
                    count(*) filter (where status = 'EXPIRED' or valid_to < ?) as expired_count,
                    count(*) filter (where status = 'ACTIVE' and valid_to >= ? and valid_to <= ?) as due_7,
                    count(*) filter (where status = 'ACTIVE' and valid_to > ? and valid_to <= ?) as due_30,
                    count(*) filter (where status = 'ACTIVE' and valid_to > ? and valid_to <= ?) as due_90
                from app.certificates
                """,
                (rs, row) -> new ExpiryBuckets(
                        rs.getLong("expired_count"),
                        rs.getLong("due_7"),
                        rs.getLong("due_30"),
                        rs.getLong("due_90")),
                today,
                today,
                today.plusDays(7),
                today.plusDays(7),
                today.plusDays(30),
                today.plusDays(30),
                today.plusDays(90));
    }

    @Override
    public PageResult<CertificateDashboardRow> certificatesWithClaimCounts(int page, int size) {
        Long total = jdbc.queryForObject("select count(*) from app.certificates", Long.class);
        List<CertificateDashboardRow> content = jdbc.query(
                """
                select c.id, c.brand_id, c.certificate_type_code, c.issuer, c.certificate_number,
                       c.valid_from, c.valid_to, c.document_key, c.document_sha256, c.status,
                       s.party_id, s.lot_id,
                       (select count(distinct (l.lot_id, l.claim_type_code, l.provenance_lot_id))
                        from app.lot_claim_ledger l
                        where l.certificate_id = c.id) as affected_claims
                from app.certificates c
                join app.certificate_scopes s on s.certificate_id = c.id
                order by c.valid_to asc, c.id
                limit ? offset ?
                """,
                (rs, row) -> new CertificateDashboardRow(
                        new CertificateView(
                                rs.getObject("id", UUID.class),
                                rs.getObject("brand_id", UUID.class),
                                rs.getString("certificate_type_code"),
                                rs.getString("issuer"),
                                rs.getString("certificate_number"),
                                rs.getObject("valid_from", LocalDate.class),
                                rs.getObject("valid_to", LocalDate.class),
                                rs.getString("document_key"),
                                rs.getString("document_sha256"),
                                rs.getString("status"),
                                rs.getObject("party_id", UUID.class),
                                rs.getObject("lot_id", UUID.class)),
                        rs.getLong("affected_claims")),
                size,
                (long) page * size);
        return new PageResult<>(content, page, size, total == null ? 0 : total);
    }
}
