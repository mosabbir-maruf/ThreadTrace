package com.threadtrace.application.party;

import com.threadtrace.application.party.PartyModels.CreateFacility;
import com.threadtrace.application.party.PartyModels.CreateParty;
import com.threadtrace.application.party.PartyModels.CreateProductionLine;
import com.threadtrace.application.party.PartyModels.FacilityView;
import com.threadtrace.application.party.PartyModels.PartyView;
import com.threadtrace.application.party.PartyModels.ProductionLineView;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PartyApplicationService {
    private final PartyRepository repository;

    public PartyApplicationService(PartyRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public PartyView createParty(BrandScope scope, CreateParty command) {
        PartyView result = repository.createParty(UUID.randomUUID(), command);
        scope.brandId().ifPresent(brandId -> repository.grantBrandAccess(brandId, result.id()));
        return result;
    }

    @Transactional(readOnly = true)
    public PageResult<PartyView> listParties(BrandScope scope, int page, int size) {
        return repository.listParties(scope.brandId().orElse(null), scope.auditor(), page, size);
    }

    @Transactional
    public FacilityView createFacility(BrandScope scope, CreateFacility command) {
        if (!repository.canAccessParty(scope.brandId().orElse(null), scope.auditor(), command.partyId())) {
            throw new com.threadtrace.application.error.ResourceNotFoundException("Party was not found");
        }
        return repository.createFacility(UUID.randomUUID(), command);
    }

    @Transactional(readOnly = true)
    public PageResult<FacilityView> listFacilities(BrandScope scope, int page, int size) {
        return repository.listFacilities(scope.brandId().orElse(null), scope.auditor(), page, size);
    }

    @Transactional
    public ProductionLineView createProductionLine(BrandScope scope, CreateProductionLine command) {
        if (!repository.canAccessFacility(
                scope.brandId().orElse(null), scope.auditor(), command.facilityId())) {
            throw new com.threadtrace.application.error.ResourceNotFoundException("Facility was not found");
        }
        return repository.createProductionLine(UUID.randomUUID(), command);
    }

    @Transactional(readOnly = true)
    public PageResult<ProductionLineView> listProductionLines(BrandScope scope, int page, int size) {
        return repository.listProductionLines(scope.brandId().orElse(null), scope.auditor(), page, size);
    }
}
