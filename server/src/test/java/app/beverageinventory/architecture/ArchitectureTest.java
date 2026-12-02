package app.beverageinventory.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Package boundaries from .claude/rules/server-architecture.md. The layer
 * packages match at any depth (..api.., ..service.., ..repository..,
 * ..domain..), so both app.beverageinventory.api and a feature package such as
 * app.beverageinventory.supplier.api are covered. Layers that have no classes
 * yet are optional.
 */
class ArchitectureTest {

    private static final String ROOT = "app.beverageinventory";

    // JavaClasses is the type ArchRule.check takes; ArchUnit has no interface for it.
    @SuppressWarnings("PMD.LooseCoupling")
    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    @SuppressWarnings("PMD.LooseCoupling")
    private static final JavaClasses TESTS = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.ONLY_INCLUDE_TESTS)
            .importPackages(ROOT);

    @Test
    void domainDependsOnlyOnTheJdk() {
        classes().that().resideInAPackage("..domain..")
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "..domain..")
                .because("pure business rules must be unit-tested and mutation-tested without Quarkus, JPA or CDI")
                .check(PRODUCTION);
    }

    @Test
    void layersAreAccessedOnlyFromAbove() {
        layeredArchitecture()
                .consideringOnlyDependenciesInLayers()
                .withOptionalLayers(true)
                .layer("Api").definedBy("..api..")
                .layer("Service").definedBy("..service..")
                .layer("Repository").definedBy("..repository..")
                .layer("Domain").definedBy("..domain..")
                .whereLayer("Api").mayNotBeAccessedByAnyLayer()
                .whereLayer("Service").mayOnlyBeAccessedByLayers("Api")
                .whereLayer("Repository").mayOnlyBeAccessedByLayers("Service")
                .whereLayer("Domain").mayOnlyBeAccessedByLayers("Api", "Service", "Repository")
                .check(PRODUCTION);
    }

    @Test
    void topLevelPackagesHaveNoCycles() {
        slices().matching(ROOT + ".(*)..")
                .should().beFreeOfCycles()
                .check(PRODUCTION);
    }

    @Test
    void quarkusTestsAreTaggedAsIntegration() {
        classes().that().areAnnotatedWith(QuarkusTest.class)
                .or().areAnnotatedWith(QuarkusIntegrationTest.class)
                .should().beAnnotatedWith(integrationTag())
                .because("untagged Quarkus tests would run in the fast test task and in PIT,"
                        + " which restarts the application for every mutant")
                .check(TESTS);
    }

    private static DescribedPredicate<JavaAnnotation<?>> integrationTag() {
        return DescribedPredicate.describe("@Tag(\"integration\")",
                annotation -> annotation.getRawType().isEquivalentTo(Tag.class)
                        && "integration".equals(annotation.get("value").orElse(null)));
    }
}
