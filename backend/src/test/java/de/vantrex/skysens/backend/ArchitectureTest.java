package de.vantrex.skysens.backend;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

/**
 * The backend's layering (docs/architecture/backend.md): every feature is a hexagon of {@code domain},
 * {@code application} ({@code port.in}, {@code port.out}, {@code service}) and {@code adapter}, and dependencies point
 * inwards. Features talk to each other only through the other feature's {@code application.port.in} (use cases) and
 * {@code domain}.
 */
@AnalyzeClasses(packages = ArchitectureTest.ROOT, importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    static final String ROOT = "de.vantrex.skysens.backend";

    /** What may be imported by code that must not know any framework. */
    private static final String[] PLAIN = {"java..", "de.vantrex.skysens.shared..", ROOT + ".common.error..",
            ROOT + ".common.validation.."};

    /** Technology that belongs in adapters only. */
    private static final String[] ADAPTER_TECHNOLOGY = {"..adapter..", "org.springframework.web..",
            "org.springframework.http..", "jakarta.servlet..", "org.springframework.jdbc..", "jakarta.persistence..",
            "org.springframework.data..", "org.hibernate..", "tools.jackson..", "com.fasterxml.jackson..",
            "com.nimbusds..", "org.jsoup.."};

    @ArchTest
    static final ArchRule domainIsPlainJava = classes().that().resideInAPackage(ROOT + ".*.domain..")
            .should().onlyDependOnClassesThat().resideInAnyPackage(concat(PLAIN, "..domain.."))
            .because("the domain holds the rules and knows no framework, database or HTTP");

    @ArchTest
    static final ArchRule applicationKnowsNoAdapters = noClasses().that().resideInAPackage(ROOT + ".*.application..")
            .should().dependOnClassesThat().resideInAnyPackage(ADAPTER_TECHNOLOGY)
            .because("use cases reach the outside world only through their ports");

    @ArchTest
    static final ArchRule portsDontKnowServices = noClasses().that().resideInAPackage(ROOT + ".*.application.port..")
            .should().dependOnClassesThat().resideInAPackage(ROOT + ".*.application.service..");

    @ArchTest
    static final ArchRule inboundAdaptersUseUseCases = noClasses().that().resideInAPackage(ROOT + ".*.adapter.in..")
            .should().dependOnClassesThat().resideInAnyPackage(ROOT + ".*.adapter.out..",
                    ROOT + ".*.application.service..", ROOT + ".*.application.port.out..")
            .because("controllers call use cases (port.in), never services or persistence directly");

    @ArchTest
    static final ArchRule outboundAdaptersDontCallIn = noClasses().that().resideInAPackage(ROOT + ".*.adapter.out..")
            .should().dependOnClassesThat().resideInAnyPackage(ROOT + ".*.adapter.in..",
                    ROOT + ".*.application.port.in..");

    @ArchTest
    static final ArchRule commonKnowsNoFeature = noClasses().that().resideInAPackage(ROOT + ".common..")
            .should().dependOnClassesThat(resideInAPackage(ROOT + ".*..")
                    .and(not(resideInAPackage(ROOT + ".common..")))
                    .as("feature classes"));

    @ArchTest
    static final ArchRule commonHelpersArePlainJava = classes().that().resideInAnyPackage(ROOT + ".common.error..",
                    ROOT + ".common.validation..", ROOT + ".common.ratelimit..")
            .should().onlyDependOnClassesThat().resideInAnyPackage(concat(PLAIN, ROOT + ".common.ratelimit.."))
            .because("domain and application code use them");

    @ArchTest
    static final ArchRule featuresMeetAtUseCases = classes().that().resideInAPackage(ROOT + ".*..")
            .and().resideOutsideOfPackage(ROOT + ".common..")
            .should(onlyUseOtherFeaturesThroughUseCasesOrDomain());

    private static ArchCondition<JavaClass> onlyUseOtherFeaturesThroughUseCasesOrDomain() {
        return new ArchCondition<>("use other features only through their application.port.in or domain") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                String from = feature(origin.getPackageName());
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    String target = dependency.getTargetClass().getPackageName();
                    String to = feature(target);
                    if (to == null || to.equals(from) || to.equals("common")) {
                        continue;
                    }
                    String base = ROOT + "." + to + ".";
                    boolean allowed = (target + ".").startsWith(base + "domain.")
                            || (target + ".").startsWith(base + "application.port.in.");
                    if (!allowed) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    /** The feature of a package below {@link #ROOT}, or {@code null} for the root package and outside packages. */
    private static String feature(String packageName) {
        if (!packageName.startsWith(ROOT + ".")) {
            return null;
        }
        String rest = packageName.substring(ROOT.length() + 1);
        int dot = rest.indexOf('.');
        return dot < 0 ? rest : rest.substring(0, dot);
    }

    private static String[] concat(String[] base, String... more) {
        String[] all = new String[base.length + more.length];
        System.arraycopy(base, 0, all, 0, base.length);
        System.arraycopy(more, 0, all, base.length, more.length);
        return all;
    }
}
