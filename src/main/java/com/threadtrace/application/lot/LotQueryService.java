package com.threadtrace.application.lot;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LotQueryService {
    private final TraceabilityRepository repository;

    public LotQueryService(TraceabilityRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public LotView get(BrandScope scope, UUID id) {
        return repository.findLot(scope, id).orElseThrow(() -> new ResourceNotFoundException("Lot was not found"));
    }

    @Transactional(readOnly = true)
    public LotView getByCode(BrandScope scope, String lotCode) {
        return repository
                .findLotByCode(scope, lotCode)
                .orElseThrow(() -> new ResourceNotFoundException("Lot was not found"));
    }

    @Transactional(readOnly = true)
    public PageResult<LotView> list(BrandScope scope, int page, int size) {
        return repository.listLots(scope, page, size);
    }

    @Transactional(readOnly = true)
    public PageResult<LotView> search(BrandScope scope, String query, int page, int size) {
        return repository.searchLots(scope, query, page, size);
    }
}
