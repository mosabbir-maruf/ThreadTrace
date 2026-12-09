package com.threadtrace.application.party;

import com.threadtrace.domain.shared.Confidential;
import java.time.Instant;
import java.util.UUID;

public final class PartyModels {
    private PartyModels() {}

    public record CreateParty(
            String partyTypeCode,
            String legalName,
            String publicDisplayName,
            String countryCode,
            String externalIdentifier) {}

    public record PartyView(
            UUID id,
            String partyTypeCode,
            String legalName,
            String publicDisplayName,
            String countryCode,
            String externalIdentifier,
            Instant createdAt) {}

    public record CreateFacility(
            UUID partyId,
            String name,
            String countryCode,
            String region,
            String city,
            @Confidential String exactAddress,
            @Confidential Integer workerCount) {}

    public record FacilityView(
            UUID id,
            UUID partyId,
            String name,
            String countryCode,
            String region,
            String city,
            @Confidential String exactAddress,
            @Confidential Integer workerCount,
            Instant createdAt) {}

    public record CreateProductionLine(UUID facilityId, String identifier, String name) {}

    public record ProductionLineView(
            UUID id, UUID facilityId, String identifier, String name, boolean active) {}
}
