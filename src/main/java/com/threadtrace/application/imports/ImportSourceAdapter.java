package com.threadtrace.application.imports;

import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import com.threadtrace.application.imports.ImportModels.UnifiedImportRow;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

public interface ImportSourceAdapter {
    ImportSourceType sourceType();

    List<UnifiedImportRow> parse(InputStream input) throws IOException;
}
