package com.threadtrace.batch;

import com.threadtrace.application.imports.ImportModels.ImportSourceType;
import com.threadtrace.application.imports.ImportModels.UnifiedImportRow;
import com.threadtrace.application.imports.ImportRepository;
import com.threadtrace.application.imports.ImportSourceAdapter;
import com.threadtrace.application.lot.LotEventApplicationService;
import com.threadtrace.application.phase3.PhaseThreeRepository;
import com.threadtrace.application.storage.DocumentStoragePort;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ItemReader;
import org.springframework.batch.infrastructure.item.support.ListItemReader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
public class BulkImportJobConfiguration {

    @Bean
    Job bulkImportJob(JobRepository jobRepository, Step bulkImportStep) {
        return new JobBuilder("bulkImportJob", jobRepository)
                .start(bulkImportStep)
                .build();
    }

    @Bean
    Step bulkImportStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            ItemReader<UnifiedImportRow> importRowReader,
            ImportRowProcessor importRowProcessor,
            ImportOutcomeWriter importOutcomeWriter) {
        return new StepBuilder("bulkImportStep", jobRepository)
                .<UnifiedImportRow, ImportRowOutcome>chunk(25)
                .transactionManager(transactionManager)
                .reader(importRowReader)
                .processor(importRowProcessor)
                .writer(importOutcomeWriter)
                .listener(importOutcomeWriter)
                .build();
    }

    @Bean
    @StepScope
    ItemReader<UnifiedImportRow> importRowReader(
            @Value("#{jobParameters['sourceType']}") String sourceType,
            @Value("#{jobParameters['documentKey']}") String documentKey,
            List<ImportSourceAdapter> adapters,
            DocumentStoragePort storage)
            throws IOException {
        Map<ImportSourceType, ImportSourceAdapter> byType = adapters.stream()
                .collect(Collectors.toMap(ImportSourceAdapter::sourceType, Function.identity()));
        ImportSourceAdapter adapter = byType.get(ImportSourceType.valueOf(sourceType));
        if (adapter == null) {
            throw new IllegalArgumentException("Unsupported import source type: " + sourceType);
        }
        try (InputStream stream = storage.open(documentKey)) {
            return new ListItemReader<>(adapter.parse(stream));
        }
    }

    @Bean
    @StepScope
    ImportRowProcessor importRowProcessor(
            @Value("#{jobParameters['jobId']}") String jobId,
            @Value("#{jobParameters['brandId']}") String brandId,
            ImportRepository importRepository,
            PhaseThreeRepository phaseThreeRepository) {
        return new ImportRowProcessor(
                UUID.fromString(jobId),
                UUID.fromString(brandId),
                importRepository,
                phaseThreeRepository);
    }

    @Bean
    @StepScope
    ImportOutcomeWriter importOutcomeWriter(
            @Value("#{jobParameters['jobId']}") String jobId,
            @Value("#{jobParameters['brandId']}") String brandId,
            @Value("#{jobParameters['actorId']}") String actorId,
            LotEventApplicationService lotEvents,
            ImportRepository importRepository,
            PlatformTransactionManager transactionManager) {
        return new ImportOutcomeWriter(
                UUID.fromString(jobId),
                UUID.fromString(brandId),
                UUID.fromString(actorId),
                lotEvents,
                importRepository,
                transactionManager);
    }
}
