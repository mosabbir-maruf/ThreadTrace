package com.threadtrace.application.passport;

import com.threadtrace.application.passport.PassportModels.PassportBuildSource;
import java.util.Map;

@FunctionalInterface
public interface PassportSectionContributor {
    void contribute(PassportBuildSource source, Map<String, Object> extensions);
}
