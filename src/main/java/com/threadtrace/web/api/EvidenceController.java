package com.threadtrace.web.api;

import com.threadtrace.application.audit.AuditService;
import com.threadtrace.application.phase3.CertificateApplicationService;
import com.threadtrace.application.phase3.PhaseThreeModels.CertificateView;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimSeed;
import com.threadtrace.application.phase3.PhaseThreeModels.CreateCertificateCommand;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.security.BrandScopeResolver;
import com.threadtrace.application.shared.PageResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Validated
@RequestMapping("/api/v1/evidence/certificates")
public class EvidenceController {
    private final CertificateApplicationService certificates;
    private final BrandScopeResolver scopes;
    private final AuditService audit;

    public EvidenceController(
            CertificateApplicationService certificates,
            BrandScopeResolver scopes,
            AuditService audit) {
        this.certificates = certificates;
        this.scopes = scopes;
        this.audit = audit;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    CertificateView create(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID requestedBrandId,
            @Valid @RequestPart("certificate") CertificateRequest request,
            @RequestPart("document") MultipartFile document)
            throws IOException {
        BrandScope scope = scopes.resolve(authentication, requestedBrandId);
        return certificates.create(
                scope,
                request.toCommand(),
                document.getInputStream(),
                document.getOriginalFilename() == null ? "certificate.bin" : document.getOriginalFilename(),
                document.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : document.getContentType(),
                document.getSize());
    }

    @GetMapping
    PageResult<CertificateView> list(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return certificates.list(scopes.resolve(authentication, brandId), page, size);
    }

    @GetMapping("/{id}")
    CertificateView detail(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @PathVariable UUID id) {
        return certificates.get(scopes.resolve(authentication, brandId), id);
    }

    @GetMapping("/{id}/document")
    ResponseEntity<InputStreamResource> document(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @PathVariable UUID id)
            throws IOException {
        BrandScope scope = scopes.resolve(authentication, brandId);
        var stream = certificates.open(scope, id);
        audit.record(
                authentication.getName(),
                "EVIDENCE_DOCUMENT_DOWNLOAD",
                "CERTIFICATE",
                id.toString(),
                Map.of("channel", "REST_API"));
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("certificate-" + id)
                                .build()
                                .toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(new InputStreamResource(stream));
    }

    record CertificateRequest(
            @NotNull UUID brandId,
            @NotBlank String type,
            @NotBlank String issuer,
            @NotBlank String number,
            @NotNull LocalDate validFrom,
            @NotNull LocalDate validTo,
            UUID partyId,
            UUID lotId,
            Map<String, Object> metadata,
            @Valid List<ClaimRequest> claims) {
        CreateCertificateCommand toCommand() {
            return new CreateCertificateCommand(
                    brandId,
                    type,
                    issuer,
                    number,
                    validFrom,
                    validTo,
                    partyId,
                    lotId,
                    metadata == null ? Map.of() : metadata,
                    claims == null ? List.of() : claims.stream().map(ClaimRequest::toModel).toList());
        }
    }

    record ClaimRequest(
            @NotBlank String claimType,
            @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal quantity,
            @NotBlank String unitCode) {
        ClaimSeed toModel() {
            return new ClaimSeed(claimType, quantity, unitCode);
        }
    }
}
