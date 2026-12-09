package com.threadtrace.application.imports;

import com.threadtrace.application.audit.AuditService;
import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.imports.ImportModels.ImportJobDetail;
import com.threadtrace.application.imports.ImportModels.ImportJobView;
import com.threadtrace.application.imports.ImportModels.ImportRejectionView;
import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import com.threadtrace.application.storage.DocumentStoragePort;
import com.threadtrace.application.storage.DocumentStoragePort.DocumentMetadata;
import com.threadtrace.application.storage.DocumentStoragePort.StoredDocument;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ImportApplicationService {
    private final ImportRepository repository;
    private final DocumentStoragePort storage;
    private final ImportJobLauncher launcher;
    private final AuditService audit;
    private final Clock clock;

    @Autowired
    public ImportApplicationService(
            ImportRepository repository,
            DocumentStoragePort storage,
            ImportJobLauncher launcher,
            AuditService audit) {
        this(repository, storage, launcher, audit, Clock.systemUTC());
    }

    ImportApplicationService(
            ImportRepository repository,
            DocumentStoragePort storage,
            ImportJobLauncher launcher,
            AuditService audit,
            Clock clock) {
        this.repository = repository;
        this.storage = storage;
        this.launcher = launcher;
        this.audit = audit;
        this.clock = clock;
    }

    public ImportJobView submit(
            BrandScope scope,
            UUID brandId,
            UUID actorId,
            String actorUsername,
            ImportSourceType sourceType,
            InputStream fileStream,
            String filename,
            String contentType,
            long size)
            throws IOException {
        if (!scope.permits(brandId)) {
            throw new ResourceNotFoundException("Brand-scoped resource was not found");
        }
        StoredDocument stored = storage.store(
                fileStream, new DocumentMetadata(filename, contentType, size));
        UUID jobId = UUID.randomUUID();
        ImportJobView created = new ImportJobView(
                jobId,
                brandId,
                sourceType.name(),
                stored.originalFilename(),
                stored.storageKey(),
                "RUNNING",
                0,
                0,
                0,
                actorId,
                clock.instant(),
                null,
                Map.of("sha256", stored.sha256()));
        repository.createJob(created);
        audit.record(
                actorUsername,
                "BULK_IMPORT_SUBMITTED",
                "IMPORT_JOB",
                jobId.toString(),
                Map.of("brandId", brandId.toString(), "sourceType", sourceType.name(), "filename", stored.originalFilename()));
        launcher.runImport(jobId, brandId, actorId, sourceType, stored.storageKey());
        return repository.findJob(scope, jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Import job was not found"));
    }

    @Transactional(readOnly = true)
    public PageResult<ImportJobView> list(BrandScope scope, int page, int size) {
        return repository.listJobs(scope, page, size);
    }

    @Transactional(readOnly = true)
    public ImportJobDetail detail(BrandScope scope, UUID jobId, int page, int size) {
        ImportJobView job = repository.findJob(scope, jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Import job was not found"));
        PageResult<ImportRejectionView> rejections = repository.listRejections(scope, jobId, page, size);
        return new ImportJobDetail(job, rejections);
    }

    @Transactional(readOnly = true)
    public String rejectionsCsv(BrandScope scope, UUID jobId) {
        return CsvRejectionReportFormatter.format(repository.allRejections(scope, jobId));
    }
}
