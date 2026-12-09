package com.threadtrace.application.passport;

import com.threadtrace.application.passport.PassportModels.ClaimRecalculatedEvent;
import com.threadtrace.application.phase3.PhaseThreeModels.CertificateExpiredEvent;
import java.util.LinkedHashSet;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
public class PassportRefreshListener {
    private final PassportRepository repository;
    private final PassportApplicationService passports;

    public PassportRefreshListener(
            PassportRepository repository, PassportApplicationService passports) {
        this.repository = repository;
        this.passports = passports;
    }

    @EventListener
    @Order(Ordered.LOWEST_PRECEDENCE)
    public void certificateExpired(CertificateExpiredEvent event) {
        new LinkedHashSet<>(repository.affectedByCertificate(event.certificateId()))
                .forEach(passports::refresh);
    }

    @EventListener
    @Order(Ordered.LOWEST_PRECEDENCE)
    public void claimsRecalculated(ClaimRecalculatedEvent event) {
        new LinkedHashSet<>(repository.affectedByLot(event.lotId())).forEach(passports::refresh);
    }
}
