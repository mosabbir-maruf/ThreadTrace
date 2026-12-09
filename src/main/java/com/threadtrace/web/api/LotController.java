package com.threadtrace.web.api;

import com.threadtrace.application.lot.LotEventApplicationService;
import com.threadtrace.application.lot.LotModels.Edge;
import com.threadtrace.application.lot.LotModels.EventResult;
import com.threadtrace.application.lot.LotModels.LotDraft;
import com.threadtrace.application.lot.LotModels.LotLink;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.lot.LotModels.RecordEventCommand;
import com.threadtrace.application.lot.LotQueryService;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.security.BrandScopeResolver;
import com.threadtrace.application.shared.PageResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/lots")
@Tag(name = "Lots and immutable events")
public class LotController {
    private final LotQueryService queries;
    private final LotEventApplicationService events;
    private final BrandScopeResolver scopes;

    public LotController(
            LotQueryService queries, LotEventApplicationService events, BrandScopeResolver scopes) {
        this.queries = queries;
        this.events = events;
        this.scopes = scopes;
    }

    @GetMapping
    @Operation(summary = "List lots visible in caller's brand scope")
    PageResult<LotView> list(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "50") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return queries.list(scopes.resolve(authentication, brandId), page, size);
    }

    @GetMapping("/{lotId}")
    @Operation(summary = "Fetch single lot details")
    LotView detail(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(description = "Lot UUID (default: seeded shipment DEMO-SHIP-01)", example = "70000000-0000-0000-0000-000000000009")
            @PathVariable UUID lotId) {
        return queries.get(scopes.resolve(authentication, brandId), lotId);
    }

    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record receive, split, merge, ship, or compensating correction event")
    EventResult record(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID requestedBrandId,
            @Valid @RequestBody EventRequest request) {
        BrandScope scope = scopes.resolve(authentication, requestedBrandId);
        UUID actorId = UUID.nameUUIDFromBytes(authentication.getName().getBytes(StandardCharsets.UTF_8));
        return events.record(
                scope,
                actorId,
                new RecordEventCommand(
                        request.brandId(),
                        request.eventTypeCode(),
                        request.processStepCode(),
                        request.occurredAt(),
                        request.facilityId(),
                        request.productionLineId(),
                        request.correctionOfEventId(),
                        request.newLots() == null ? List.of() : request.newLots().stream().map(NewLotRequest::toModel).toList(),
                        request.links() == null ? List.of() : request.links().stream().map(LinkRequest::toModel).toList(),
                        request.edges() == null ? List.of() : request.edges().stream().map(EdgeRequest::toModel).toList(),
                        request.payload() == null ? Map.of() : request.payload()));
    }

    record EventRequest(
            @Schema(example = "11111111-1111-1111-1111-111111111111") @NotNull UUID brandId,
            @Schema(example = "RECEIVE") @Pattern(regexp = "RECEIVE|CUT|SEW|WASH_DYE|FINISH|PACK|SHIP|CORRECT") String eventTypeCode,
            @Schema(example = "RECEIVE") @NotBlank String processStepCode,
            @Schema(example = "2026-12-09T12:00:00Z") @NotNull Instant occurredAt,
            @Schema(example = "41111111-1111-1111-1111-111111111111") UUID facilityId,
            @Schema(nullable = true) UUID productionLineId,
            @Schema(nullable = true) UUID correctionOfEventId,
            @Valid List<NewLotRequest> newLots,
            @Valid List<LinkRequest> links,
            @Schema(example = "[]") @Valid List<EdgeRequest> edges,
            @Schema(example = "{\"batch\":\"MILL-LOT-SWAGGER-01\"}") Map<String, Object> payload) {}

    record NewLotRequest(
            @Schema(example = "70000000-0000-0000-0000-000000000101") @NotNull UUID id,
            @Schema(example = "DEMO-FAB-API-01") @NotBlank String lotCode,
            @Schema(example = "FABRIC") @NotBlank String lotKindCode,
            @Schema(example = "31111111-1111-1111-1111-111111111111") @NotNull UUID ownerPartyId,
            @Schema(example = "41111111-1111-1111-1111-111111111111") UUID facilityId,
            @Schema(example = "100") @NotNull @DecimalMin("0") BigDecimal quantity,
            @Schema(example = "kg") @NotBlank String unitCode,
            @Schema(example = "100") @DecimalMin("0") BigDecimal massKg,
            @Schema(example = "0") @Min(0) Integer pieceCount,
            @Schema(example = "18.50") @DecimalMin("0") BigDecimal unitPrice,
            @Schema(example = "EUR") @Pattern(regexp = "[A-Z]{3}") String currency,
            @Schema(example = "{\"fibreComposition\":{\"Recycled cotton\":80,\"Organic cotton\":20}}") Map<String, Object> materialAttributes) {
        LotDraft toModel() {
            return new LotDraft(
                    id,
                    lotCode,
                    lotKindCode,
                    ownerPartyId,
                    facilityId,
                    quantity,
                    unitCode,
                    massKg,
                    pieceCount,
                    unitPrice,
                    currency,
                    materialAttributes == null ? Map.of() : materialAttributes);
        }
    }

    record LinkRequest(
            @Schema(example = "70000000-0000-0000-0000-000000000101") @NotNull UUID lotId,
            @Schema(example = "OUTPUT") @Pattern(regexp = "INPUT|OUTPUT|SUBJECT") String role,
            @Schema(example = "100") @NotNull @DecimalMin("0") BigDecimal quantity,
            @Schema(example = "kg") @NotBlank String unitCode,
            @Schema(example = "100") @DecimalMin("0") BigDecimal massKg,
            @Schema(example = "0") @Min(0) Integer pieceCount) {
        LotLink toModel() {
            return new LotLink(lotId, role, quantity, unitCode, massKg, pieceCount);
        }
    }

    record EdgeRequest(
            @Schema(example = "70000000-0000-0000-0000-000000000001") @NotNull UUID parentLotId,
            @Schema(example = "70000000-0000-0000-0000-000000000003") @NotNull UUID childLotId,
            @Schema(example = "50") @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal transferredQuantity,
            @Schema(example = "kg") @NotBlank String unitCode,
            @Schema(example = "50") @DecimalMin("0") BigDecimal transferredMassKg,
            @Schema(example = "0") @Min(0) Integer transferredPieceCount,
            @Schema(example = "1.0") @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal allocationRatio) {
        Edge toModel() {
            return new Edge(
                    parentLotId,
                    childLotId,
                    transferredQuantity,
                    unitCode,
                    transferredMassKg,
                    transferredPieceCount,
                    allocationRatio);
        }
    }
}
