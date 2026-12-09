package com.threadtrace.web.publicsite;

import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.passport.PassportModels.PublicPassportEnvelope;
import com.threadtrace.application.passport.PublicPassportCacheReader;
import com.threadtrace.web.publicsite.dto.PublicPassportDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
@Tag(name = "Public Digital Product Passport")
public class PublicPassportController {
    private final PublicPassportCacheReader passports;

    public PublicPassportController(PublicPassportCacheReader passports) {
        this.passports = passports;
    }

    @GetMapping("/p/{code}")
    @Operation(summary = "Public HTML Digital Product Passport")
    Object html(
            @Parameter(example = "PP-DEMO-001") @PathVariable String code,
            @Parameter(example = "1") @RequestParam(name = "v", required = false) Integer version,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            Model model,
            HttpServletResponse response) {
        try {
            PublicPassportEnvelope envelope = passports.read(code, version);
            if (envelope.etag().equals(ifNoneMatch)) return notModified(envelope);
            headers(response, envelope);
            model.addAttribute("publicNav", "passport");
            model.addAttribute("passport", PublicPassportDto.from(envelope.snapshot()));
            model.addAttribute("historical", envelope.historical());
            return "public/passport";
        } catch (ResourceNotFoundException exception) {
            response.setStatus(404);
            model.addAttribute("publicNav", "passport");
            model.addAttribute("passportCode", code);
            return "public/passport-not-found";
        }
    }

    @GetMapping(value = "/p/{code}.json", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    @Operation(summary = "Public JSON Digital Product Passport")
    ResponseEntity<PublicPassportDto> json(
            @Parameter(example = "PP-DEMO-001") @PathVariable String code,
            @Parameter(example = "1") @RequestParam(name = "v", required = false) Integer version,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        PublicPassportEnvelope envelope = passports.read(code, version);
        if (envelope.etag().equals(ifNoneMatch)) return notModified(envelope);
        return ResponseEntity.ok()
                .eTag(envelope.etag())
                .cacheControl(cacheControl(envelope))
                .header(HttpHeaders.VARY, "Accept")
                .body(PublicPassportDto.from(envelope.snapshot()));
    }

    @GetMapping("/p/{code}/qr")
    @Operation(summary = "Public HTML QR specimen page")
    Object qrPage(
            @Parameter(example = "PP-DEMO-001") @PathVariable String code,
            @Parameter(example = "1") @RequestParam(name = "v", required = false) Integer version,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            Model model,
            HttpServletResponse response) {
        try {
            PublicPassportEnvelope envelope = passports.read(code, version);
            if (envelope.etag().equals(ifNoneMatch)) return notModified(envelope);
            headers(response, envelope);
            PublicPassportDto dto = PublicPassportDto.from(envelope.snapshot());
            String query = "?v=" + dto.version();
            model.addAttribute("publicNav", "passport");
            model.addAttribute("passport", dto);
            model.addAttribute("historical", envelope.historical());
            model.addAttribute("qrUrl", "/p/" + dto.passportCode() + "/qr.svg" + query);
            model.addAttribute("targetUrl", "/p/" + dto.passportCode() + query);
            return "public/qr";
        } catch (ResourceNotFoundException exception) {
            response.setStatus(404);
            model.addAttribute("publicNav", "passport");
            model.addAttribute("passportCode", code);
            return "public/passport-not-found";
        }
    }

    @GetMapping(value = "/p/{code}/qr.svg", produces = "image/svg+xml")
    @ResponseBody
    @Operation(summary = "Server-generated ZXing SVG QR code")
    ResponseEntity<String> qr(
            @Parameter(example = "PP-DEMO-001") @PathVariable String code,
            @Parameter(example = "1") @RequestParam(name = "v", required = false) Integer version,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        PublicPassportEnvelope envelope = passports.read(code, version);
        if (envelope.etag().equals(ifNoneMatch)) return notModified(envelope);
        String target = "/p/" + code + (version == null ? "" : "?v=" + version);
        return ResponseEntity.ok()
                .eTag(envelope.etag())
                .cacheControl(cacheControl(envelope))
                .header(HttpHeaders.VARY, "Accept")
                .body(QrSvgGenerator.generate(target));
    }

    @GetMapping("/p/{code}/integrity")
    @Operation(summary = "Public cryptographic integrity summary page")
    Object integrity(
            @Parameter(example = "PP-DEMO-001") @PathVariable String code,
            @Parameter(example = "1") @RequestParam(name = "v", required = false) Integer version,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            Model model,
            HttpServletResponse response) {
        try {
            PublicPassportEnvelope envelope = passports.read(code, version);
            if (envelope.etag().equals(ifNoneMatch)) return notModified(envelope);
            headers(response, envelope);
            model.addAttribute("publicNav", "passport");
            model.addAttribute("passport", PublicPassportDto.from(envelope.snapshot()));
            model.addAttribute("historical", envelope.historical());
            return "public/integrity-summary";
        } catch (ResourceNotFoundException exception) {
            response.setStatus(404);
            model.addAttribute("publicNav", "passport");
            model.addAttribute("passportCode", code);
            return "public/passport-not-found";
        }
    }

    private <T> ResponseEntity<T> notModified(PublicPassportEnvelope envelope) {
        return ResponseEntity.status(304)
                .eTag(envelope.etag())
                .header(HttpHeaders.CACHE_CONTROL, cacheControl(envelope).getHeaderValue())
                .header(HttpHeaders.VARY, "Accept")
                .build();
    }

    private void headers(HttpServletResponse response, PublicPassportEnvelope envelope) {
        response.setHeader(HttpHeaders.ETAG, envelope.etag());
        response.setHeader(HttpHeaders.CACHE_CONTROL, cacheControl(envelope).getHeaderValue());
        response.setHeader(HttpHeaders.VARY, "Accept");
    }

    private CacheControl cacheControl(PublicPassportEnvelope envelope) {
        return envelope.historical()
                ? CacheControl.maxAge(java.time.Duration.ofDays(1)).cachePublic().immutable()
                : CacheControl.maxAge(java.time.Duration.ofSeconds(60))
                        .cachePublic()
                        .staleWhileRevalidate(java.time.Duration.ofSeconds(300));
    }
}
