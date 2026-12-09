package com.threadtrace.application.party;

import com.threadtrace.application.party.PartyModels.CreateFacility;
import com.threadtrace.application.party.PartyModels.CreateParty;
import com.threadtrace.application.party.PartyModels.CreateProductionLine;
import com.threadtrace.application.party.PartyModels.FacilityView;
import com.threadtrace.application.party.PartyModels.PartyView;
import com.threadtrace.application.party.PartyModels.ProductionLineView;
import com.threadtrace.application.shared.PageResult;
import java.util.UUID;

public interface PartyRepository {
    PartyView createParty(UUID id, CreateParty command);

    PageResult<PartyView> listParties(UUID brandId, boolean auditor, int page, int size);

    FacilityView createFacility(UUID id, CreateFacility command);

    PageResult<FacilityView> listFacilities(UUID brandId, boolean auditor, int page, int size);

    ProductionLineView createProductionLine(UUID id, CreateProductionLine command);

    PageResult<ProductionLineView> listProductionLines(UUID brandId, boolean auditor, int page, int size);

    void grantBrandAccess(UUID brandId, UUID partyId);

    boolean canAccessParty(UUID brandId, boolean auditor, UUID partyId);

    boolean canAccessFacility(UUID brandId, boolean auditor, UUID facilityId);
}
