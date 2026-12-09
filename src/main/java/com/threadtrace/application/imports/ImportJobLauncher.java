package com.threadtrace.application.imports;

import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import java.util.UUID;

public interface ImportJobLauncher {
    void runImport(
            UUID jobId,
            UUID brandId,
            UUID actorId,
            ImportSourceType sourceType,
            String documentKey);
}
