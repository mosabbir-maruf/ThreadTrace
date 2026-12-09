package com.threadtrace.application.phase3;

import com.threadtrace.application.phase3.PhaseThreeModels.ExpiryAlert;
import com.threadtrace.application.phase3.PhaseThreeModels.QualityFinding;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QualityQueryService {
    private final PhaseThreeRepository repository;

    public QualityQueryService(PhaseThreeRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public PageResult<QualityFinding> findings(
            BrandScope scope, String type, String severity, int page, int size) {
        return repository.findings(scope, type, severity, page, size);
    }

    @Transactional(readOnly = true)
    public PageResult<ExpiryAlert> alerts(BrandScope scope, int page, int size) {
        return repository.alerts(scope, page, size);
    }
}
