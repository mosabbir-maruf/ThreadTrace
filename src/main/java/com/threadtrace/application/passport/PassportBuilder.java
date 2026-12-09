package com.threadtrace.application.passport;

import com.threadtrace.application.integrity.CanonicalJson;
import com.threadtrace.application.passport.PassportModels.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class PassportBuilder {
    private final PassportValidationPolicy validation;
    private final List<PassportSectionContributor> contributors;
    private final CanonicalJson canonicalJson;

    public PassportBuilder(
            PassportValidationPolicy validation,
            List<PassportSectionContributor> contributors,
            ObjectMapper objectMapper) {
        this.validation = validation;
        this.contributors = List.copyOf(contributors);
        this.canonicalJson = new CanonicalJson(objectMapper);
    }

    public BuiltPassport build(PassportBuildSource source) {
        Map<String, Object> extensions = new LinkedHashMap<>();
        contributors.forEach(contributor -> contributor.contribute(source, extensions));
        List<VerifiedClaim> claims = source.claims().stream()
                .filter(claim -> validation.publishable(claim, source.generatedAt()))
                .map(claim -> new VerifiedClaim(
                        claim.type(),
                        claim.label(),
                        claim.percentage(),
                        claim.certificateType(),
                        claim.certificateNumber(),
                        claim.validFrom(),
                        claim.validUntil()))
                .toList();
        var publicSnapshot = new PublicPassportSnapshot(
                source.passportCode(),
                source.version(),
                source.styleCode(),
                source.shipmentId(),
                source.generatedAt(),
                java.util.stream.IntStream.rangeClosed(1, source.version()).boxed().toList(),
                Map.copyOf(source.fibreComposition()),
                List.copyOf(source.journey()),
                claims,
                source.footprintPerPiece(),
                List.copyOf(source.careAndRepair()),
                List.copyOf(source.endOfLife()),
                Map.copyOf(extensions),
                new IntegritySummary(true, source.upstreamRootHash(), "", source.generatedAt()));
        String sha = sha256(canonicalJson.serialize(publicSnapshot));
        publicSnapshot = new PublicPassportSnapshot(
                publicSnapshot.passportCode(),
                publicSnapshot.version(),
                publicSnapshot.styleCode(),
                publicSnapshot.shipmentId(),
                publicSnapshot.generatedAt(),
                publicSnapshot.availableVersions(),
                publicSnapshot.fibreComposition(),
                publicSnapshot.journey(),
                publicSnapshot.claims(),
                publicSnapshot.footprintPerPiece(),
                publicSnapshot.careAndRepair(),
                publicSnapshot.endOfLife(),
                publicSnapshot.extensions(),
                new IntegritySummary(true, source.upstreamRootHash(), sha, source.generatedAt()));
        var brand = new BrandPassportSnapshot(
                publicSnapshot, source.brandId(), List.copyOf(source.internalSupplierIds()), Map.copyOf(extensions));
        var auditor = new AuditorPassportSnapshot(
                brand,
                List.copyOf(source.suppliers()),
                List.copyOf(source.openFindings()),
                Map.copyOf(extensions));
        String etag = "\"" + sha256(canonicalJson.serialize(publicSnapshot)) + "\"";
        var earliest = claims.stream()
                .map(VerifiedClaim::validUntil)
                .min(java.util.Comparator.naturalOrder())
                .orElse(null);
        return new BuiltPassport(source, publicSnapshot, brand, auditor, sha, etag, earliest);
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
