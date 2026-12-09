package com.threadtrace.web.factory;

import com.threadtrace.application.error.BusinessRuleViolationException;
import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.imports.ImportApplicationService;
import com.threadtrace.application.imports.ImportModels.ImportJobDetail;
import com.threadtrace.application.imports.ImportModels.ImportJobView;
import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.security.BrandScopeResolver;
import com.threadtrace.application.shared.PageResult;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

@Controller
@RequestMapping("/factory/imports")
public class FactoryImportPortalController {
    private final ImportApplicationService imports;
    private final BrandScopeResolver scopes;

    public FactoryImportPortalController(
            ImportApplicationService imports, BrandScopeResolver scopes) {
        this.imports = imports;
        this.scopes = scopes;
    }

    @GetMapping
    String list(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID headerBrandId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));
        BrandScope scope = scopes.resolvePortal(authentication, brandId != null ? brandId : headerBrandId);
        PageResult<ImportJobView> jobs = imports.list(scope, safePage, safeSize);
        model.addAttribute("jobs", jobs);
        model.addAttribute("activeBrandId", scope.brandId().orElse(null));
        model.addAttribute("accessibleBrands", scopes.accessibleBrands(authentication));
        model.addAttribute("totalPages", Math.max(1, (int) Math.ceil((double) jobs.totalElements() / safeSize)));
        model.addAttribute("navSection", "imports");
        return "portal/factory-imports";
    }

    @PostMapping
    String upload(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID headerBrandId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam("sourceType") ImportSourceType sourceType,
            @RequestParam("file") MultipartFile file)
            throws IOException {
        if (file.isEmpty()) {
            throw new BusinessRuleViolationException("Uploaded import file cannot be empty");
        }
        UUID effectiveBrandId = brandId != null ? brandId : headerBrandId;
        BrandScope scope = scopes.resolvePortal(authentication, effectiveBrandId);
        UUID resolvedBrand = scope.brandId()
                .orElseGet(() -> effectiveBrandId);
        if (resolvedBrand == null) {
            throw new BusinessRuleViolationException("brandId is required for bulk imports");
        }
        UUID actorId = UUID.nameUUIDFromBytes(authentication.getName().getBytes(StandardCharsets.UTF_8));
        ImportJobView job = imports.submit(
                scope,
                resolvedBrand,
                actorId,
                authentication.getName(),
                sourceType,
                file.getInputStream(),
                file.getOriginalFilename() == null ? "import.dat" : file.getOriginalFilename(),
                file.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : file.getContentType(),
                file.getSize());
        return "redirect:/factory/imports/" + job.id();
    }

    @GetMapping("/{jobId}")
    String detail(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID headerBrandId,
            @RequestParam(required = false) UUID brandId,
            @PathVariable UUID jobId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            Model model) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(200, size));
        BrandScope scope = scopes.resolvePortal(authentication, brandId != null ? brandId : headerBrandId);
        ImportJobDetail detail = imports.detail(scope, jobId, safePage, safeSize);
        model.addAttribute("detail", detail);
        model.addAttribute("activeBrandId", scope.brandId().orElse(null));
        model.addAttribute("totalPages", Math.max(1, (int) Math.ceil((double) detail.rejections().totalElements() / safeSize)));
        model.addAttribute("navSection", "imports");
        return "portal/factory-import-detail";
    }

    @GetMapping(value = "/{jobId}/rejections.csv", produces = "text/csv")
    ResponseEntity<String> rejectionsCsv(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID headerBrandId,
            @RequestParam(required = false) UUID brandId,
            @PathVariable UUID jobId) {
        BrandScope scope = scopes.resolvePortal(authentication, brandId != null ? brandId : headerBrandId);
        String csv = imports.rejectionsCsv(scope, jobId);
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

    @ExceptionHandler(ResourceNotFoundException.class)
    String notFound(ResourceNotFoundException exception, HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        model.addAttribute("message", exception.getMessage());
        return "portal/not-found";
    }
}
