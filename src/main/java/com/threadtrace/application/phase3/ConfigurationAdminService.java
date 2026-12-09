package com.threadtrace.application.phase3;

import com.threadtrace.application.phase3.PhaseThreeModels.EmissionFactor;
import com.threadtrace.application.phase3.PhaseThreeModels.ProcessRule;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConfigurationAdminService {
    private final PhaseThreeRepository repository;

    public ConfigurationAdminService(PhaseThreeRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void createCertificateType(String code, String name, List<String> claims) {
        repository.createCertificateType(code, name, claims);
    }

    @Transactional
    public void createClaimType(String code, String name, String publicLabel) {
        repository.createClaimType(code, name, publicLabel);
    }

    @Transactional
    public void createProcessStep(String code, String name, int sequence) {
        repository.createProcessStep(code, name, sequence);
    }

    @Transactional
    public UUID createFactor(EmissionFactor factor, LocalDate validFrom) {
        return repository.createFactor(factor, validFrom);
    }

    @Transactional
    public UUID createRule(ProcessRule rule, String ruleCode, Instant validFrom) {
        return repository.createRule(rule, ruleCode, validFrom);
    }
}
