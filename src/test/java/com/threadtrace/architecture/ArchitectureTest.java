package com.threadtrace.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.threadtrace.domain.shared.Confidential;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RestController;

class ArchitectureTest {

    private static JavaClasses productionClasses;

    @BeforeAll
    static void importProductionClasses() {
        productionClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.threadtrace");
    }

    @Test
    void domainIsFrameworkIndependent() {
        rule(noClasses().that().resideInAPackage("com.threadtrace.domain..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAnyPackage(
                                "org.springframework..",
                                "jakarta.persistence..",
                                "org.hibernate..",
                                "org.thymeleaf..",
                                "io.lettuce.."))
                .check(productionClasses);
    }

    @Test
    void applicationDoesNotDependOnAdapters() {
        rule(noClasses().that().resideInAPackage("com.threadtrace.application..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAPackage("com.threadtrace.adapters.."))
                .check(productionClasses);
    }

    @Test
    void applicationDoesNotDependOnWeb() {
        rule(noClasses().that().resideInAPackage("com.threadtrace.application..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAPackage("com.threadtrace.web.."))
                .check(productionClasses);
    }

    @Test
    void adaptersDoNotDependOnWeb() {
        rule(noClasses().that().resideInAPackage("com.threadtrace.adapters..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAPackage("com.threadtrace.web.."))
                .check(productionClasses);
    }

    @Test
    void webDoesNotDependOnPersistenceImplementations() {
        rule(noClasses().that().resideInAPackage("com.threadtrace.web..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAPackage("com.threadtrace.adapters.persistence.."))
                .check(productionClasses);
    }

    @Test
    void controllersDoNotDependOnRepositories() {
        rule(noClasses().that().areAnnotatedWith(Controller.class)
                        .or()
                        .areAnnotatedWith(RestController.class)
                        .should()
                        .dependOnClassesThat()
                        .haveSimpleNameEndingWith("Repository"))
                .check(productionClasses);
    }

    @Test
    void publicWebDoesNotDependOnBrandOrAuditorWeb() {
        rule(noClasses().that().resideInAPackage("com.threadtrace.web.publicsite..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAnyPackage(
                                "com.threadtrace.web.brand..",
                                "com.threadtrace.web.auditor..",
                                "com.threadtrace.web.factory..",
                                "com.threadtrace.web.portal.."))
                .check(productionClasses);
    }

    @Test
    void publicWebDoesNotDependOnConfidentialTypes() {
        rule(noClasses().that().resideInAPackage("com.threadtrace.web.publicsite..")
                        .should()
                        .dependOnClassesThat()
                        .areAnnotatedWith(Confidential.class))
                .check(productionClasses);
    }

    @Test
    void publicDtoFieldsCannotBeConfidential() {
        rule(fields().that()
                        .areDeclaredInClassesThat()
                        .resideInAPackage("com.threadtrace.web.publicsite.dto..")
                        .should()
                        .notBeAnnotatedWith(Confidential.class))
                .check(productionClasses);
    }

    @Test
    void persistenceEntitiesStayInPersistenceAdapter() {
        rule(classes().that().areAnnotatedWith("jakarta.persistence.Entity")
                        .should()
                        .resideInAPackage("com.threadtrace.adapters.persistence.."))
                .check(productionClasses);
    }

    @Test
    void publicControllersAreNotTransactional() {
        rule(methods().that()
                        .areDeclaredInClassesThat()
                        .resideInAPackage("com.threadtrace.web.publicsite..")
                        .should()
                        .notBeAnnotatedWith(Transactional.class))
                .check(productionClasses);
    }

    @Test
    void batchDoesNotDependOnWeb() {
        rule(noClasses().that().resideInAPackage("com.threadtrace.batch..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAPackage("com.threadtrace.web.."))
                .check(productionClasses);
    }

    @Test
    void packageSlicesAreFreeOfCycles() {
        rule(slices().matching("com.threadtrace.(*)..").should().beFreeOfCycles()).check(productionClasses);
    }

    @Test
    void layersRespectDependencyDirection() {
        rule(layeredArchitecture()
                        .consideringOnlyDependenciesInLayers()
                        .layer("Web")
                        .definedBy("com.threadtrace.web..")
                        .layer("Adapters")
                        .definedBy("com.threadtrace.adapters..")
                        .layer("Application")
                        .definedBy("com.threadtrace.application..")
                        .layer("Domain")
                        .definedBy("com.threadtrace.domain..")
                        .whereLayer("Domain")
                        .mayOnlyBeAccessedByLayers("Application", "Adapters")
                        .whereLayer("Application")
                        .mayOnlyBeAccessedByLayers("Web", "Adapters")
                        .whereLayer("Web")
                        .mayNotBeAccessedByAnyLayer())
                .check(productionClasses);
    }

    private ArchRule rule(ArchRule rule) {
        return rule.allowEmptyShould(true);
    }
}
