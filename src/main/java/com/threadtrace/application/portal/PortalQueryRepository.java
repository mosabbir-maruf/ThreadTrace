package com.threadtrace.application.portal;

import com.threadtrace.application.portal.PortalModels.CertificateDashboardRow;
import com.threadtrace.application.portal.PortalModels.ExpiryBuckets;
import com.threadtrace.application.shared.PageResult;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface PortalQueryRepository {
    Optional<UUID> findShipmentIdByPassportCode(String passportCode);

    ExpiryBuckets expiryBuckets(LocalDate today);

    PageResult<CertificateDashboardRow> certificatesWithClaimCounts(int page, int size);
}
