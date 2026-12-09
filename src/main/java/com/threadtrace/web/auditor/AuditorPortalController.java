package com.threadtrace.web.auditor;

import com.threadtrace.application.audit.AuditService;
import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.phase3.CertificateApplicationService;
import com.threadtrace.application.phase3.CertificateExpiryService;
import com.threadtrace.application.phase3.PhaseThreeModels.QualityFinding;
import com.threadtrace.application.phase3.QualityQueryService;
import com.threadtrace.application.portal.PortalModels.AuditorIntegrityView;
import com.threadtrace.application.portal.PortalModels.EvidenceDashboardView;
import com.threadtrace.application.portal.PortalQueryService;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/auditor")
public class AuditorPortalController {
    private final PortalQueryService portal;
    private final QualityQueryService quality;
    private final CertificateApplicationService certificates;
    private final CertificateExpiryService expiry;
    private final AuditService audit;

    public AuditorPortalController(
            PortalQueryService portal,
            QualityQueryService quality,
            CertificateApplicationService certificates,
            CertificateExpiryService expiry,
            AuditService audit) {
        this.portal = portal;
        this.quality = quality;
        this.certificates = certificates;
        this.expiry = expiry;
        this.audit = audit;
    }

    @GetMapping("/integrity")
    String integrity(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) UUID lotId,
            Model model) {
        String effectiveQuery = (query != null && !query.isBlank())
                ? query.trim()
                : (lotId != null ? lotId.toString() : "");
        model.addAttribute("query", effectiveQuery);
        model.addAttribute("navSection", "integrity");
        if (!effectiveQuery.isBlank()) {
            try {
                AuditorIntegrityView view = portal.verifyIntegrity(effectiveQuery);
                model.addAttribute("integrityView", view);
            } catch (ResourceNotFoundException exception) {
                model.addAttribute("searchError", exception.getMessage());
            }
        }
        return "portal/auditor-integrity";
    }

    @GetMapping("/findings")
    String findings(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String severity,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));
        String normalizedType = type != null && !type.isBlank() ? type.trim() : null;
        String normalizedSeverity = severity != null && !severity.isBlank() ? severity.trim() : null;
        PageResult<QualityFinding> result = quality.findings(
                BrandScope.allBrandsAuditor(), normalizedType, normalizedSeverity, safePage, safeSize);
        model.addAttribute("findings", result);
        model.addAttribute("selectedType", normalizedType == null ? "" : normalizedType);
        model.addAttribute("selectedSeverity", normalizedSeverity == null ? "" : normalizedSeverity);
        model.addAttribute("totalPages", Math.max(1, (int) Math.ceil((double) result.totalElements() / safeSize)));
        model.addAttribute("navSection", "findings");
        return "portal/auditor-findings";
    }

    @GetMapping("/evidence")
    String evidence(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Boolean swept,
            Model model) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));
        EvidenceDashboardView dashboard = portal.evidenceDashboard(safePage, safeSize);
        model.addAttribute("dashboard", dashboard);
        model.addAttribute("alerts", quality.alerts(BrandScope.allBrandsAuditor(), 0, 20));
        model.addAttribute("swept", Boolean.TRUE.equals(swept));
        model.addAttribute("totalPages", Math.max(1, (int) Math.ceil((double) dashboard.certificates().totalElements() / safeSize)));
        model.addAttribute("navSection", "evidence");
        return "portal/auditor-evidence";
    }

    @PostMapping("/evidence/expiry-sweep")
    String sweep(Authentication authentication) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        expiry.scan(today);
        audit.record(
                authentication.getName(),
                "EXPIRY_SWEEP_TRIGGERED",
                "CERTIFICATES",
                today.toString(),
                Map.of("channel", "PORTAL"));
        return "redirect:/auditor/evidence?swept=true";
    }

    @GetMapping("/evidence/{id}/document")
    ResponseEntity<InputStreamResource> downloadDocument(
            Authentication authentication, @PathVariable UUID id) throws IOException {
        var stream = certificates.open(BrandScope.allBrandsAuditor(), id);
        audit.record(
                authentication.getName(),
                "EVIDENCE_DOCUMENT_DOWNLOAD",
                "CERTIFICATE",
                id.toString(),
                Map.of("channel", "PORTAL"));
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

    @ExceptionHandler(ResourceNotFoundException.class)
    String notFound(ResourceNotFoundException exception, HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        model.addAttribute("message", exception.getMessage());
        return "portal/not-found";
    }
}
