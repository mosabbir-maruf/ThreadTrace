package com.threadtrace.adapters.persistence;

import com.threadtrace.application.lot.LotModels.ChainEntry;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.phase3.PhaseThreeModels.CertificateView;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

final class JdbcSupport {
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private JdbcSupport() {}

    static String toJson(ObjectMapper mapper, Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Unable to serialize JSON", exception);
        }
    }

    static Map<String, Object> readMap(ObjectMapper mapper, String value) {
        try {
            return mapper.readValue(value, MAP_TYPE);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to read stored JSON", exception);
        }
    }

    static <T> T readValue(ObjectMapper mapper, String value, Class<T> type) {
        try {
            return mapper.readValue(value, type);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to read stored snapshot", exception);
        }
    }

    static Object uuidArray(Collection<UUID> ids) {
        return ids.toArray(UUID[]::new);
    }

    static List<UUID> uuidList(Array array) throws SQLException {
        Object[] values = (Object[]) array.getArray();
        List<UUID> out = new ArrayList<>(values.length);
        for (Object value : values) {
            out.add(value instanceof UUID id ? id : UUID.fromString(value.toString()));
        }
        return out;
    }

    static List<Long> longList(Array array) throws SQLException {
        Object[] values = (Object[]) array.getArray();
        List<Long> out = new ArrayList<>(values.length);
        for (Object value : values) {
            out.add(((Number) value).longValue());
        }
        return out;
    }

    static LotView mapLot(ResultSet rs, ObjectMapper mapper) throws SQLException {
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
                readMap(mapper, rs.getString("material_attributes")),
                rs.getTimestamp("created_at").toInstant());
    }

    static ChainEntry mapChainEntry(ResultSet rs) throws SQLException {
        return new ChainEntry(
                rs.getObject("lot_id", UUID.class),
                rs.getLong("sequence_no"),
                rs.getObject("event_id", UUID.class),
                rs.getBytes("previous_hash"),
                rs.getBytes("event_hash"),
                rs.getString("event_type_code"),
                rs.getTimestamp("occurred_at").toInstant(),
                rs.getString("canonical_payload"));
    }

    static CertificateView mapCertificate(ResultSet rs) throws SQLException {
        return new CertificateView(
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
                rs.getObject("lot_id", UUID.class));
    }
}
