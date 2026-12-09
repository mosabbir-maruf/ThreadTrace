package com.threadtrace.application.passport;

import com.threadtrace.application.passport.PassportModels.BuildClaim;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class StrictPassportValidationPolicy implements PassportValidationPolicy {
    @Override
    public boolean publishable(BuildClaim claim, Instant generatedAt) {
        return claim.ledgerEligible()
                && claim.certificateActive()
                && claim.supportedByCertificateType()
                && !claim.overclaimed()
                && !claim.orphanBacked()
                && !claim.blockingFinding()
                && !generatedAt.isBefore(claim.validFrom())
                && !generatedAt.isAfter(claim.validUntil());
    }
}
