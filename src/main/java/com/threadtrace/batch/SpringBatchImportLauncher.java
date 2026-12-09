package com.threadtrace.batch;

import com.threadtrace.application.imports.ImportJobLauncher;
import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import java.util.UUID;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.stereotype.Component;

@Component
public class SpringBatchImportLauncher implements ImportJobLauncher {
    private final JobOperator jobOperator;
    private final Job bulkImportJob;

    public SpringBatchImportLauncher(JobOperator jobOperator, Job bulkImportJob) {
        this.jobOperator = jobOperator;
        this.bulkImportJob = bulkImportJob;
    }

    @Override
    public void runImport(
            UUID jobId,
            UUID brandId,
            UUID actorId,
            ImportSourceType sourceType,
            String documentKey) {
        JobParameters parameters = new JobParametersBuilder()
                .addString("jobId", jobId.toString())
                .addString("brandId", brandId.toString())
                .addString("actorId", actorId.toString())
                .addString("sourceType", sourceType.name())
                .addString("documentKey", documentKey)
                .toJobParameters();
        try {
            jobOperator.start(bulkImportJob, parameters);
        } catch (Exception exception) {
            throw new IllegalStateException("Bulk import job failed to execute", exception);
        }
    }
}
