package com.threadtrace.application.phase3;

import com.threadtrace.application.lot.LotQueryService;
import com.threadtrace.application.phase3.PhaseThreeModels.TraceResult;
import com.threadtrace.application.security.BrandScope;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LineageQueryService {
    private final PhaseThreeRepository repository;
    private final LotQueryService lots;

    public LineageQueryService(PhaseThreeRepository repository, LotQueryService lots) {
        this.repository = repository;
        this.lots = lots;
    }

    @Transactional(readOnly = true)
    public TraceResult trace(BrandScope scope, UUID lotId, String direction, int maxDepth) {
        UUID brandId = lots.get(scope, lotId).brandId();
        boolean forward = switch (direction) {
            case "forward" -> true;
            case "backward" -> false;
            default -> throw new IllegalArgumentException("Direction must be forward or backward");
        };
        return new TraceResult(lotId, direction, repository.trace(brandId, lotId, forward, maxDepth));
    }
}
