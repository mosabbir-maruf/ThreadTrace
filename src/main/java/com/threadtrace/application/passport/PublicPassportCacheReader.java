package com.threadtrace.application.passport;

import com.threadtrace.application.passport.PassportModels.PublicPassportEnvelope;

public interface PublicPassportCacheReader {
    PublicPassportEnvelope read(String passportCode, Integer version);
}
