package com.threadtrace.application.passport;

import com.threadtrace.application.passport.PassportModels.BuiltPassport;

public interface PublicPassportCacheWriter {
    void publish(BuiltPassport passport);

    void evict(String passportCode);
}
