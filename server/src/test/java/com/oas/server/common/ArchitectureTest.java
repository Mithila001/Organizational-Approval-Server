package com.oas.server.common;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
  @Test
  void controllersUseServicesAndTechnicalDomainsAvoidBusinessOrchestration() {
    var classes =
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.oas.server");
    noClasses()
        .that()
        .haveSimpleNameEndingWith("Controller")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("org.springframework.jdbc..", "jakarta.persistence..")
        .check(classes);
    noClasses()
        .that()
        .resideInAnyPackage("..audit..", "..notification..", "..workflow.execution..")
        .and()
        .haveSimpleNameNotEndingWith("Controller")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("..orchestration..")
        .check(classes);
    noClasses()
        .that()
        .resideInAnyPackage("..security..", "..workflow.validation..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("..user..")
        .check(classes);
  }
}
