package com.example.skillmateai;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.freeze.FreezingArchRule.freeze;

/**
 * Violations that existed when a rule was added are recorded in src/test/resources/archunit.
 * New ones fail the build; fixed ones are removed from the record automatically.
 */
@AnalyzeClasses(packages = "com.example.skillmateai", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllersGoThroughServices = freeze(noClasses()
            .that().haveSimpleNameEndingWith("Controller")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository"));

    @ArchTest
    static final ArchRule jobsAreChangedOnlyThroughGenerationService = noClasses()
            .that().resideOutsideOfPackage("..generation..")
            .should().dependOnClassesThat().resideInAnyPackage("..generation.persistence..", "..generation.domain..");

    @ArchTest
    static final ArchRule videoRecordsAreChangedOnlyThroughTheVideoPackage = noClasses()
            .that().resideOutsideOfPackage("..video..")
            .should().dependOnClassesThat().resideInAnyPackage("..video.persistence..");
}
