package com.medusa.application;

import static com.tngtech.archunit.base.DescribedPredicate.alwaysTrue;
import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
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
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

/** Keeps the module boundaries in {@code docs/ARCHITECTURE_DECISIONS.md} intact. */
class ArchitectureTest {

    private static final Pattern FEATURE = Pattern.compile("com\\.medusa\\.core\\.(\\w+)\\.(controller|dto)");

    private static final Pattern MODULE = Pattern.compile("com\\.medusa\\.modules\\.(\\w+)(\\..*)?");

    private static final String MODULE_API = "com.medusa.modules.*.api..";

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
        assertThat(features).contains("authentication", "roles", "users");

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
        slices().matching("com.medusa.modules.(*)..").should().notDependOnEachOther()
                .ignoreDependency(alwaysTrue(), resideInAPackage(MODULE_API))
                .check(CLASSES);
    }

    /** One module may use another only through the other's published API (decision 25). */
    @Test
    void modulesReachOtherModulesOnlyThroughTheirApi() {
        for (String module : modules()) {
            String root = "com.medusa.modules." + module;
            noClasses().that().resideInAPackage("com.medusa.modules..").and().resideOutsideOfPackage(root + "..")
                    .should().dependOnClassesThat(
                            resideInAPackage(root + "..").and(not(resideInAPackage(root + ".api.."))))
                    .check(CLASSES);
        }
    }

    /** Phase 2 Done check: Inventory knows Warehouse only through medusa-warehouse-api. */
    @Test
    void inventoryUsesWarehouseOnlyThroughItsApi() {
        noClasses().that().resideInAPackage("com.medusa.modules.inventory..")
                .should().dependOnClassesThat(resideInAPackage("com.medusa.modules.warehouse..")
                        .and(not(resideInAPackage("com.medusa.modules.warehouse.api.."))))
                .check(CLASSES);
        classes().that().resideInAPackage("com.medusa.modules.warehouse..")
                .should().onlyDependOnClassesThat(not(resideInAPackage("com.medusa.modules.inventory..")))
                .check(CLASSES);
    }

    @Test
    void moduleApisHoldOnlyContractsAndJdkTypes() {
        classes().that().resideInAPackage(MODULE_API)
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "com.medusa.contracts..", MODULE_API)
                .allowEmptyShould(true)
                .check(CLASSES);
        noClasses().that().resideInAPackage(MODULE_API)
                .should().beAnnotatedWith(Component.class).orShould().beAnnotatedWith(Service.class)
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    private static Set<String> modules() {
        Set<String> modules = CLASSES.stream()
                .map(JavaClass::getPackageName)
                .map(MODULE::matcher)
                .filter(Matcher::matches)
                .map(matcher -> matcher.group(1))
                .collect(Collectors.toSet());
        assertThat(modules).contains("sample", "warehouse", "inventory", "supplier", "procurement", "sales", "quality", "planning", "workflow", "rules", "reports");
        return modules;
    }
}
