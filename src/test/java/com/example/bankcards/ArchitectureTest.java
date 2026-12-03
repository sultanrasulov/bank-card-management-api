package com.example.bankcards;

import static com.tngtech.archunit.lang.conditions.ArchConditions.haveSimpleNameEndingWith;
import static com.tngtech.archunit.lang.conditions.ArchConditions.implement;
import static com.tngtech.archunit.lang.conditions.ArchConditions.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.codeUnits;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.example.bankcards.entity.DomainException;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitAccessTarget;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.time.Clock;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.data.repository.Repository;
import org.springframework.web.bind.annotation.RestController;

class ArchitectureTest {

  private static final String ROOT = "com.example.bankcards";
  private static final String CONFIG = ROOT + ".config";
  private static final String CONTROLLER = ROOT + ".controller";
  private static final String DTO = ROOT + ".dto";
  private static final String ENTITY = ROOT + ".entity";
  private static final String EXCEPTION = ROOT + ".exception";
  private static final String REPOSITORY = ROOT + ".repository";
  private static final String SECURITY = ROOT + ".security";
  private static final String SERVICE = ROOT + ".service";
  private static final String UTIL = ROOT + ".util";

  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_PACKAGE_INFOS)
          .importPackages(ROOT);

  private static final DescribedPredicate<JavaAccess<?>> READS_THE_SYSTEM_CLOCK_OR_ZONE =
      DescribedPredicate.describe(
          "a read of the system clock or the default zone",
          access ->
              access.getTarget() instanceof CodeUnitAccessTarget target
                  && readsTheSystemClockOrZone(target));

  @Test
  @Tag("R24")
  void everyClassLiesInTheStarterPackages() {
    classes()
        .should()
        .resideInAnyPackage(
            ROOT, CONFIG, CONTROLLER, DTO, ENTITY, EXCEPTION, REPOSITORY, SECURITY, SERVICE, UTIL)
        .check(CLASSES);
  }

  @Test
  @Tag("R24")
  void rootPackageHoldsOnlyTheApplicationClass() {
    classes()
        .that()
        .resideInAPackage(ROOT)
        .should()
        .beAnnotatedWith(SpringBootApplication.class)
        .check(CLASSES);
  }

  @Test
  void packagesDependOnlyAsTheirRolesAllow() {
    layeredArchitecture()
        .consideringOnlyDependenciesInLayers()
        // A package without classes yet is a layer still to come, not a broken rule.
        .withOptionalLayers(true)
        .layer("application")
        .definedBy(ROOT)
        .layer("config")
        .definedBy(CONFIG)
        .layer("controller")
        .definedBy(CONTROLLER)
        .layer("dto")
        .definedBy(DTO)
        .layer("entity")
        .definedBy(ENTITY)
        .layer("exception")
        .definedBy(EXCEPTION)
        .layer("repository")
        .definedBy(REPOSITORY)
        .layer("security")
        .definedBy(SECURITY)
        .layer("service")
        .definedBy(SERVICE)
        .layer("util")
        .definedBy(UTIL)
        .whereLayer("application")
        .mayNotAccessAnyLayer()
        .whereLayer("entity")
        .mayNotAccessAnyLayer()
        .whereLayer("util")
        .mayNotAccessAnyLayer()
        .whereLayer("service")
        .mayOnlyAccessLayers("entity", "repository", "util")
        .whereLayer("repository")
        .mayOnlyAccessLayers("entity", "util")
        .whereLayer("controller")
        .mayOnlyAccessLayers("service", "dto", "entity", "security")
        .whereLayer("dto")
        .mayOnlyAccessLayers("entity", "service")
        .whereLayer("security")
        .mayOnlyAccessLayers("entity", "repository")
        .whereLayer("exception")
        .mayOnlyAccessLayers("entity")
        .check(CLASSES);
  }

  @Test
  void packagesAreFreeOfCycles() {
    slices().matching(ROOT + ".(*)..").should().beFreeOfCycles().check(CLASSES);
  }

  @Test
  void restControllersAreControllersOrTheErrorPage() {
    classes()
        .that()
        .areAnnotatedWith(RestController.class)
        .should(resideInAPackage(CONTROLLER).and(haveSimpleNameEndingWith("Controller")))
        .orShould(resideInAPackage(EXCEPTION).and(implement(ErrorController.class)))
        .because("the HTTP adapter is the controller package; only the error page lives apart")
        .check(CLASSES);
  }

  @Test
  void springDataRepositoriesAreRepositories() {
    classes()
        .that()
        .areAssignableTo(Repository.class)
        .should(resideInAPackage(REPOSITORY).and(haveSimpleNameEndingWith("Repository")))
        .because("persistence is the repository package, and its interfaces say what they are")
        .check(CLASSES);
  }

  @Test
  void noClassReadsTheDatabaseDriversOwnTypes() {
    noClasses()
        .should()
        .dependOnClassesThat()
        .resideInAPackage("org.postgresql..")
        .because("only the constraint translator, when it arrives, reads PostgreSQL's own error")
        .check(CLASSES);
  }

  @Test
  void onlyConfigReadsProperties() {
    noClasses()
        .that()
        .resideOutsideOfPackage(CONFIG)
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(Value.class, ConfigurationProperties.class)
        .because("configuration reaches the code as constructor arguments")
        .check(CLASSES);
  }

  @Test
  void onlyServicesAreTransactional() {
    noClasses()
        .that()
        .resideOutsideOfPackage(SERVICE)
        .should()
        .dependOnClassesThat()
        .haveFullyQualifiedName("org.springframework.transaction.annotation.Transactional")
        .orShould()
        .dependOnClassesThat()
        .haveFullyQualifiedName("jakarta.transaction.Transactional")
        .because("a public service method is the transaction boundary")
        .check(CLASSES);
  }

  @Test
  void onlyConfigReadsTheSystemClockOrZone() {
    noClasses()
        .that()
        .resideOutsideOfPackage(CONFIG)
        .should()
        .accessTargetWhere(READS_THE_SYSTEM_CLOCK_OR_ZONE)
        .orShould()
        .dependOnClassesThat()
        .areAssignableTo(Date.class)
        .orShould()
        .dependOnClassesThat()
        .areAssignableTo(Calendar.class)
        .because("time comes only from the Clock bean, so tests control it")
        .check(CLASSES);
  }

  @Test
  void theDomainModelIsPlainJavaWithPersistenceAnnotations() {
    classes()
        .that()
        .resideInAPackage(ENTITY)
        .should()
        .onlyDependOnClassesThat()
        .resideInAnyPackage(
            ENTITY,
            "java..",
            "jakarta.persistence..",
            "org.hibernate.annotations..",
            "org.jspecify.annotations..")
        .because("the domain model depends on no framework but its mapping")
        .check(CLASSES);
  }

  @Test
  void theUtilitiesArePlainJava() {
    classes()
        .that()
        .resideInAPackage(UTIL)
        .should()
        .onlyDependOnClassesThat()
        .resideInAnyPackage(UTIL, "java..", "javax.crypto..", "org.jspecify.annotations..")
        .because("the cipher and the hash need nothing but the JDK")
        .check(CLASSES);
  }

  @Test
  void theDomainAndTheServicesKnowNoHttp() {
    noClasses()
        .that()
        .resideInAnyPackage(ENTITY, SERVICE)
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "jakarta.servlet..", "org.springframework.web..", "org.springframework.http..")
        .because("HTTP stays in the adapters")
        .check(CLASSES);
  }

  @Test
  void theDomainDeclaresNoCheckedException() {
    codeUnits()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(ENTITY)
        .should(DECLARE_NO_CHECKED_EXCEPTION)
        .because("Spring rolls a transaction back only on an unchecked exception")
        .check(CLASSES);
  }

  @Test
  void everyExceptionOfTheDomainIsTheDomainException() {
    classes()
        .that()
        .resideInAPackage(ENTITY)
        .and()
        .areAssignableTo(Throwable.class)
        .should()
        .beAssignableTo(DomainException.class)
        .because("the error boundary maps a domain error by its code")
        .check(CLASSES);
  }

  @Test
  void noFieldInjection() {
    NO_CLASSES_SHOULD_USE_FIELD_INJECTION.check(CLASSES);
  }

  @Test
  void noStandardStreams() {
    NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS.check(CLASSES);
  }

  @Test
  void noJavaUtilLogging() {
    NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING.check(CLASSES);
  }

  @Test
  void noGenericExceptions() {
    NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS.check(CLASSES);
  }

  private static final ArchCondition<JavaCodeUnit> DECLARE_NO_CHECKED_EXCEPTION =
      new ArchCondition<>("declare no checked exception") {
        @Override
        public void check(JavaCodeUnit codeUnit, ConditionEvents events) {
          codeUnit.getThrowsClause().getTypes().stream()
              .filter(type -> !type.isAssignableTo(RuntimeException.class))
              .filter(type -> !type.isAssignableTo(Error.class))
              .forEach(type ->
                  events.add(
                      SimpleConditionEvent.violated(
                          codeUnit,
                          codeUnit.getFullName() + " declares the checked " + type.getName())));
        }
      };

  private static boolean readsTheSystemClockOrZone(CodeUnitAccessTarget target) {
    JavaClass owner = target.getOwner();
    String name = target.getName();
    List<JavaClass> parameters = target.getRawParameterTypes();
    // now(Clock) reads the given clock; every other now() reads the system clock.
    boolean nowWithoutClock =
        name.equals("now")
            && owner.getPackageName().equals("java.time")
            && !(parameters.size() == 1 && parameters.get(0).isEquivalentTo(Clock.class));
    return nowWithoutClock
        || (owner.isEquivalentTo(Clock.class)
            && Set.of("systemUTC", "systemDefaultZone", "system").contains(name))
        || (owner.isEquivalentTo(System.class) && name.equals("currentTimeMillis"))
        || (owner.isEquivalentTo(ZoneId.class) && name.equals("systemDefault"))
        || (owner.isEquivalentTo(TimeZone.class) && name.equals("getDefault"));
  }
}
