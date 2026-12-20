package com.stocknews;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.freeze.FreezingArchRule;

/**
 * The structure rules of .github/instructions (project, architecture, coding standards) as tests. One package per feature
 * holds its controllers, services, repositories and entities; the layers are told apart by the class name suffix. When a
 * rule fails, fix the code; add an exception only with a reason next to it.
 */
@AnalyzeClasses(packages = "com.stocknews", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllersDoNotUseRepositories = noClasses().that().haveSimpleNameEndingWith("Controller")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository")
            .because("controllers delegate to a service (architecture.instructions)");

    @ArchTest
    static final ArchRule servicesAndRepositoriesDoNotKnowControllers = noClasses().that()
            .haveSimpleNameEndingWith("Service").or().haveSimpleNameEndingWith("Repository")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Controller")
            .because("dependencies run controller -> service -> repository, never back");

    @ArchTest
    static final ArchRule repositoriesDoNotUseServices = noClasses().that().haveSimpleNameEndingWith("Repository")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Service")
            .because("dependencies run controller -> service -> repository, never back");

    @ArchTest
    static final ArchRule transactionsAreNotOnControllersOrRepositories = noClasses().that()
            .haveSimpleNameEndingWith("Controller").or().haveSimpleNameEndingWith("Repository")
            .should().beAnnotatedWith("org.springframework.transaction.annotation.Transactional")
            .because("transaction boundaries belong to service workflows");

    @ArchTest
    static final ArchRule controllersAreNamedAsControllers = classes().that()
            .areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
            .should().haveSimpleNameEndingWith("Controller");

    @ArchTest
    static final ArchRule onlyRestClientConfigBuildsAnHttpClient = noClasses()
            .that().doNotHaveFullyQualifiedName("com.stocknews.common.config.RestClientConfig")
            .should().callMethod(org.springframework.web.client.RestClient.class, "builder")
            .orShould().callMethod(org.springframework.web.client.RestClient.class, "create")
            .because("every outbound call goes through the shared client with the logging and resilience interceptors "
                    + "(project.instructions: Resilience)");

    @ArchTest
    static final ArchRule noApplicationWideLayerPackages = noClasses().that()
            .resideOutsideOfPackage("com.stocknews.common..")
            .should().resideInAnyPackage("..controller..", "..service..", "..dto..", "..model..")
            .because("no application-wide layer packages: each feature owns its layers; only common holds shared types "
                    + "(architecture.instructions)")
            .allowEmptyShould(true);

    /** common holds shared infrastructure and is left out; the feature packages themselves must not depend on each other in a circle. */
    @ArchTest
    static final ArchRule noNewCyclesBetweenFeaturePackages = FreezingArchRule.freeze(
            slices().matching("com.stocknews.(*)..").should().beFreeOfCycles()
                    .ignoreDependency(resideInAPackage("com.stocknews.common.."), DescribedPredicate.alwaysTrue()));
}
