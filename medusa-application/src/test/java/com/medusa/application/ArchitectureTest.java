package com.medusa.application;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import com.medusa.contracts.module.RequiresActiveModule;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RestController;

/** Keeps the module boundaries in {@code docs/ARCHITECTURE_DECISIONS.md} intact. */
class ArchitectureTest {

    private static final Pattern FEATURE = Pattern.compile("com\\.medusa\\.core\\.(\\w+)\\.(controller|dto)");

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.medusa");

    @Test
    void contractsUseNothingButTheJdk() {
        classes().that().resideInAPackage("com.medusa.contracts..")
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "com.medusa.contracts..")
                .check(CLASSES);
    }

    @Test
    void coreDoesNotKnowModulesOrTheApplication() {
        noClasses().that().resideInAPackage("com.medusa.core..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("com.medusa.modules..", "com.medusa.application..")
                .check(CLASSES);
    }

    @Test
    void modulesUseContractsAndNotCore() {
        noClasses().that().resideInAPackage("com.medusa.modules..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("com.medusa.core..", "com.medusa.application..")
                .check(CLASSES);
    }

    @Test
    void everyModuleControllerRequiresItsModuleToBeActive() {
        classes().that().resideInAPackage("com.medusa.modules..").and().areAnnotatedWith(RestController.class)
                .should().beAnnotatedWith(RequiresActiveModule.class)
                .check(CLASSES);
    }

    @Test
    void controllersAndDtosStayInsideTheirFeature() {
        Set<String> features = CLASSES.stream()
                .map(JavaClass::getPackageName)
                .map(FEATURE::matcher)
                .filter(Matcher::matches)
                .map(matcher -> matcher.group(1))
                .collect(Collectors.toSet());
        assertThat(features).contains("authentication", "authorization", "users");

        for (String feature : features) {
            String root = "com.medusa.core." + feature;
            noClasses().that().resideOutsideOfPackage(root + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(root + ".controller..", root + ".dto..")
                    .check(CLASSES);
        }
    }

    @Test
    void controllersGoThroughServicesToReachRepositories() {
        noClasses().that().resideInAnyPackage("com.medusa..controller..", "com.medusa..dto..")
                .should().dependOnClassesThat().resideInAPackage("com.medusa..repository..")
                .check(CLASSES);
    }

    @Test
    void controllersExchangeDtosAndNotEntities() {
        noClasses().that().resideInAPackage("com.medusa..controller..")
                .should().dependOnClassesThat().resideInAPackage("com.medusa..entity..")
                .check(CLASSES);
    }

    @Test
    void featuresAndModulesDoNotDependOnEachOtherInCircles() {
        slices().matching("com.medusa.core.(*)..").should().beFreeOfCycles().check(CLASSES);
        slices().matching("com.medusa.modules.(*)..").should().notDependOnEachOther().check(CLASSES);
    }
}
