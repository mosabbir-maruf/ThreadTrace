package com.threadtrace.application.phase3;

import com.threadtrace.application.phase3.PhaseThreeModels.CertificateExpiredEvent;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

@Component
public class CertificateExpiryListener {
    private final PhaseThreeRepository repository;

    public CertificateExpiryListener(PhaseThreeRepository repository) {
        this.repository = repository;
    }

    @EventListener
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @Transactional
    public void onExpired(CertificateExpiredEvent event) {
        repository.invalidateClaims(event.certificateId());
        repository.addExpiryAlert(event.certificateId(), "EXPIRED");
        repository.addFinding(
                event.brandId(),
                event.lotId(),
                null,
                "EXPIRED_CERTIFICATE",
                "HIGH",
                Map.of(
                        "certificateId", event.certificateId(),
                        "expiredOn", event.expiredOn()));
    }
}
