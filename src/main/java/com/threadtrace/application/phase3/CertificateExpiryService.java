package com.threadtrace.application.phase3;

import com.threadtrace.application.phase3.PhaseThreeModels.CertificateExpiredEvent;
import java.time.LocalDate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CertificateExpiryService {
    private final PhaseThreeRepository repository;
    private final ApplicationEventPublisher events;

    public CertificateExpiryService(PhaseThreeRepository repository, ApplicationEventPublisher events) {
        this.repository = repository;
        this.events = events;
    }

    @Scheduled(cron = "${threadtrace.certificates.expiry-cron:0 15 1 * * *}", zone = "UTC")
    public void scheduledScan() {
        scan(LocalDate.now(java.time.ZoneOffset.UTC));
    }

    @Transactional
    public void scan(LocalDate today) {
        repository.certificatesDue(today.plusDays(30)).forEach(certificate -> {
            if (certificate.validTo().isBefore(today)) {
                repository.markCertificateExpired(certificate.id());
                events.publishEvent(new CertificateExpiredEvent(
                        certificate.id(), certificate.brandId(), certificate.lotId(), certificate.validTo()));
            } else {
                repository.addExpiryAlert(certificate.id(), "EXPIRING_30_DAYS");
            }
        });
    }
}
