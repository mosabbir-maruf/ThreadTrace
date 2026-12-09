package com.threadtrace.web.api;

import com.threadtrace.application.error.BusinessRuleViolationException;
import com.threadtrace.application.imports.ImportApplicationService;
import com.threadtrace.application.imports.ImportModels.ImportJobDetail;
import com.threadtrace.application.imports.ImportModels.ImportJobView;
import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.security.BrandScopeResolver;
import com.threadtrace.application.shared.PageResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
@RequestMapping("/api/v1/imports")
@Tag(name = "Bulk Imports")
public class ImportController {
    private final ImportApplicationService imports;
    private final BrandScopeResolver scopes;

    public ImportController(ImportApplicationService imports, BrandScopeResolver scopes) {
        this.imports = imports;
        this.scopes = scopes;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload a CSV cutting report or XLSX packing list and run Spring Batch import")
    ImportJobView submit(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID requestedBrandId,
            @Parameter(example = "CUTTING_CSV") @RequestParam("sourceType") @NotNull ImportSourceType sourceType,
            @Parameter(example = "11111111-1111-1111-1111-111111111111")
            @RequestParam(value = "brandId", required = false) UUID formBrandId,
            @RequestPart("file") MultipartFile file)
            throws IOException {
        if (file.isEmpty()) {
            throw new BusinessRuleViolationException("Uploaded import file cannot be empty");
        }
        UUID effectiveBrandId = requestedBrandId != null ? requestedBrandId : formBrandId;
        BrandScope scope = scopes.resolve(authentication, effectiveBrandId);
        UUID resolvedBrand = scope.brandId()
                .orElseGet(() -> effectiveBrandId != null ? effectiveBrandId : requestedBrandId);
        if (resolvedBrand == null) {
            throw new BusinessRuleViolationException("brandId or X-Brand-Id header is required");
        }
        UUID actorId = UUID.nameUUIDFromBytes(authentication.getName().getBytes(StandardCharsets.UTF_8));
        return imports.submit(
                scope,
                resolvedBrand,
                actorId,
                authentication.getName(),
                sourceType,
                file.getInputStream(),
                file.getOriginalFilename() == null ? "import.dat" : file.getOriginalFilename(),
                file.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : file.getContentType(),
                file.getSize());
    }

    @GetMapping
    @Operation(summary = "List bulk import jobs within caller's brand scope")
    PageResult<ImportJobView> list(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "20") @RequestParam(defaultValue = "20") @Min(1) @Max(200) int size) {
        return imports.list(scopes.resolve(authentication, brandId), page, size);
    }

    @GetMapping("/{jobId}")
    @Operation(summary = "Get bulk import job summary and paginated row rejections")
    ImportJobDetail detail(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(description = "Import job UUID returned by GET /api/v1/imports", example = "11111111-1111-1111-1111-111111111111")
            @PathVariable UUID jobId,
            @Parameter(example = "0") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(example = "50") @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return imports.detail(scopes.resolve(authentication, brandId), jobId, page, size);
    }

    @GetMapping(value = "/{jobId}/rejections.csv", produces = "text/csv")
    @Operation(summary = "Download formula-safe CSV rejection report for an import job")
    ResponseEntity<String> rejectionsCsv(
            Authentication authentication,
            @Parameter(description = "Optional brand scope UUID", example = "11111111-1111-1111-1111-111111111111")
            @RequestHeader(value = "X-Brand-Id", required = false) UUID brandId,
            @Parameter(description = "Import job UUID returned by GET /api/v1/imports", example = "11111111-1111-1111-1111-111111111111")
            @PathVariable UUID jobId) {
        String csv = imports.rejectionsCsv(scopes.resolve(authentication, brandId), jobId);
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("import-" + jobId + "-rejections.csv")
                                .build()
                                .toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
                .body(csv);
    }
}
