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
    PageResult<LotView> list(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return queries.list(scopes.resolve(authentication, brandId), page, size);
    }

    @GetMapping("/{lotId}")
    LotView detail(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @PathVariable UUID lotId) {
        return queries.get(scopes.resolve(authentication, brandId), lotId);
    }

    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record receive, split, merge, ship, or compensating correction event")
    EventResult record(
            Authentication authentication,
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
            @NotNull UUID brandId,
            @Pattern(regexp = "RECEIVE|CUT|SEW|WASH_DYE|FINISH|PACK|SHIP|CORRECT") String eventTypeCode,
            @NotBlank String processStepCode,
            @NotNull Instant occurredAt,
            UUID facilityId,
            UUID productionLineId,
            UUID correctionOfEventId,
            @Valid List<NewLotRequest> newLots,
            @Valid List<LinkRequest> links,
            @Valid List<EdgeRequest> edges,
            Map<String, Object> payload) {}

    record NewLotRequest(
            @NotNull UUID id,
            @NotBlank String lotCode,
            @NotBlank String lotKindCode,
            @NotNull UUID ownerPartyId,
            UUID facilityId,
            @NotNull @DecimalMin("0") BigDecimal quantity,
            @NotBlank String unitCode,
            @DecimalMin("0") BigDecimal massKg,
            @Min(0) Integer pieceCount,
            @DecimalMin("0") BigDecimal unitPrice,
            @Pattern(regexp = "[A-Z]{3}") String currency,
            Map<String, Object> materialAttributes) {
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
            @NotNull UUID lotId,
            @Pattern(regexp = "INPUT|OUTPUT|SUBJECT") String role,
            @NotNull @DecimalMin("0") BigDecimal quantity,
            @NotBlank String unitCode,
            @DecimalMin("0") BigDecimal massKg,
            @Min(0) Integer pieceCount) {
        LotLink toModel() {
            return new LotLink(lotId, role, quantity, unitCode, massKg, pieceCount);
        }
    }

    record EdgeRequest(
            @NotNull UUID parentLotId,
            @NotNull UUID childLotId,
            @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal transferredQuantity,
            @NotBlank String unitCode,
            @DecimalMin("0") BigDecimal transferredMassKg,
            @Min(0) Integer transferredPieceCount,
            @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal allocationRatio) {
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
