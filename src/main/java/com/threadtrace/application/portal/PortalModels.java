package com.threadtrace.application.portal;

import com.threadtrace.application.lot.LotModels.IntegrityReport;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.phase3.PhaseThreeModels.CertificateView;
import com.threadtrace.application.phase3.PhaseThreeModels.TraceResult;
import com.threadtrace.application.shared.PageResult;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PortalModels {
    private PortalModels() {}

    public record BrandTraceView(
            LotView focusLot,
            TraceResult trace,
            Map<UUID, String> lotCodes,
            Map<UUID, String> processSteps) {}

    public record ChainEntryVerification(
            long sequenceNo,
            UUID eventId,
            String eventTypeCode,
            Instant occurredAt,
            String storedHashHex,
            String status) {}

    public record LotChainVerification(
            UUID lotId,
            String lotCode,
            boolean valid,
            List<ChainEntryVerification> entries) {}

    public record AuditorIntegrityView(
            String query,
            IntegrityReport report,
            List<LotChainVerification> lotChains) {}

    public record ExpiryBuckets(
            long expired,
            long due0To7Days,
            long due8To30Days,
            long due31To90Days) {}

    public record CertificateDashboardRow(
            CertificateView certificate,
            long affectedClaimsCount) {}

    public record EvidenceDashboardView(
            ExpiryBuckets buckets,
            PageResult<CertificateDashboardRow> certificates) {}
}
