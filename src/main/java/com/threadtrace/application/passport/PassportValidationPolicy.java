package com.threadtrace.application.passport;

import com.threadtrace.application.passport.PassportModels.BuildClaim;
import java.time.Instant;

@FunctionalInterface
public interface PassportValidationPolicy {
    boolean publishable(BuildClaim claim, Instant generatedAt);
}
