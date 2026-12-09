package com.threadtrace.web.brand;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.lot.LotQueryService;
import com.threadtrace.application.portal.PortalModels.BrandTraceView;
import com.threadtrace.application.portal.PortalQueryService;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.security.BrandScopeResolver;
import com.threadtrace.application.shared.PageResult;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/brand")
public class BrandPortalController {
    private final LotQueryService lots;
    private final PortalQueryService portal;
    private final BrandScopeResolver scopes;

    public BrandPortalController(
            LotQueryService lots, PortalQueryService portal, BrandScopeResolver scopes) {
        this.lots = lots;
        this.portal = portal;
        this.scopes = scopes;
    }

    @GetMapping("/lots")
    String lots(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID headerBrandId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Model model) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));
        BrandScope scope = scopes.resolvePortal(authentication, brandId != null ? brandId : headerBrandId);
        PageResult<LotView> result = lots.search(scope, q, safePage, safeSize);
        model.addAttribute("lots", result);
        model.addAttribute("query", q == null ? "" : q);
        model.addAttribute("activeBrandId", scope.brandId().orElse(null));
        model.addAttribute("accessibleBrands", scopes.accessibleBrands(authentication));
        model.addAttribute("totalPages", Math.max(1, (int) Math.ceil((double) result.totalElements() / safeSize)));
        model.addAttribute("navSection", "lots");
        return "portal/brand-lots";
    }

    @GetMapping("/trace")
    String trace(
            Authentication authentication,
            @RequestHeader(value = "X-Brand-Id", required = false) UUID headerBrandId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false) UUID lotId,
            @RequestParam(required = false) String lotCode,
            @RequestParam(defaultValue = "backward") String direction,
            @RequestParam(defaultValue = "6") int depth,
            Model model) {
        BrandScope scope = scopes.resolvePortal(authentication, brandId != null ? brandId : headerBrandId);
        PageResult<LotView> choices = lots.list(scope, 0, 50);
        model.addAttribute("lotChoices", choices.content());
        model.addAttribute("activeBrandId", scope.brandId().orElse(null));
        model.addAttribute("accessibleBrands", scopes.accessibleBrands(authentication));
        model.addAttribute("direction", "forward".equalsIgnoreCase(direction) ? "forward" : "backward");
        model.addAttribute("depth", Math.max(1, Math.min(6, depth)));
        model.addAttribute("selectedLotId", lotId);
        model.addAttribute("lotCodeInput", lotCode == null ? "" : lotCode);
        model.addAttribute("navSection", "trace");

        if (lotId != null || (lotCode != null && !lotCode.isBlank())) {
            BrandTraceView traceView = portal.traceForBrand(
                    scope, lotId, lotCode == null ? null : lotCode.trim(), direction, depth);
            model.addAttribute("traceView", traceView);
            model.addAttribute("dag", TraceSvgDagBuilder.build(traceView));
            model.addAttribute("selectedLotId", traceView.focusLot().id());
            model.addAttribute("lotCodeInput", traceView.focusLot().lotCode());
        }
        return "portal/brand-trace";
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    String notFound(ResourceNotFoundException exception, HttpServletResponse response, Model model) {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        model.addAttribute("message", exception.getMessage());
        return "portal/not-found";
    }
}
