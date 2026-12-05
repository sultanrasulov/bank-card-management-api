package com.example.bankcards;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.conditions.ArchConditions.be;
import static com.tngtech.archunit.lang.conditions.ArchConditions.haveSimpleNameEndingWith;
import static com.tngtech.archunit.lang.conditions.ArchConditions.implement;
import static com.tngtech.archunit.lang.conditions.ArchConditions.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.codeUnits;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.constructors;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.example.bankcards.entity.CardNumber;
import com.example.bankcards.entity.ClosedAt;
import com.example.bankcards.entity.DomainException;
import com.example.bankcards.entity.EventTime;
import com.example.bankcards.entity.ExpiryDate;
import com.example.bankcards.entity.IdempotencyKey;
import com.example.bankcards.entity.IssuedAt;
import com.example.bankcards.entity.PasswordChangedAt;
import com.example.bankcards.entity.RegisteredAt;
import com.example.bankcards.entity.Username;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitAccessTarget;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaFieldAccess;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.AttributeConverter;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.data.repository.Repository;
import org.springframework.stereotype.Service;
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

  private static final DescribedPredicate<JavaClass> A_CONSTRAINT_OR_ITS_VALIDATOR =
      describe(
          "a @Valid... constraint or its ...Validator",
          type ->
              type.getSimpleName().startsWith("Valid")
                  && ((type.isAnnotation() && type.isAnnotatedWith(Constraint.class))
                      || (type.getSimpleName().endsWith("Validator")
                          && type.isAssignableTo(ConstraintValidator.class))));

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
  void aControllerNamesNoDomainTypeInItsSignatures() {
    methods()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(CONTROLLER)
        .and()
        .arePublic()
        .should(nameNoTypeOf(ENTITY))
        .because("the API speaks in its own records, so a change of the domain never changes it")
        .check(CLASSES);
  }

  @Test
  void theApisRecordsAreNamedByTheirRole() {
    classes()
        .that()
        .resideInAPackage(DTO)
        .and()
        .arePublic()
        .should(haveSimpleNameEndingWith("Request"))
        .orShould(haveSimpleNameEndingWith("Response"))
        .orShould(haveSimpleNameEndingWith("Mapper"))
        .orShould(be(A_CONSTRAINT_OR_ITS_VALIDATOR))
        .because("a reader of the API's package tells a request from a response by its name")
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
  void onlyTheConstraintTranslatorReadsTheDatabaseDriversOwnTypes() {
    noClasses()
        .that()
        .doNotHaveFullyQualifiedName(EXCEPTION + ".ConstraintTranslator")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("org.postgresql..")
        .because("one class reads PostgreSQL's own error, by the name of the broken constraint")
        .check(CLASSES);
  }

  @Test
  void servicesAreServices() {
    classes()
        .that()
        .areAnnotatedWith(Service.class)
        .should(resideInAPackage(SERVICE).and(haveSimpleNameEndingWith("Service")))
        .because("the use cases are the service package, and their classes say what they are")
        .check(CLASSES);
  }

  @Test
  void noServiceDependsOnAnotherService() {
    classes()
        .that()
        .areAnnotatedWith(Service.class)
        .should(DEPEND_ON_NO_OTHER_SERVICE)
        .because("a use case is one transaction, never one nested in another, and no cycle forms")
        .check(CLASSES);
  }

  @Test
  void servicesCatchNothing() {
    codeUnits()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(SERVICE)
        .should(HAVE_NO_TRY_CATCH_BLOCK)
        .because(
            "a caught error would commit a partial write or lose the real error at commit; errors"
                + " travel to the HTTP boundary")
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

  @Test
  void everyEventTimeNamesItsEventMethods() {
    classes()
        .that()
        .implement(EventTime.class)
        .should(
            be(
                describe(
                    "made by known event methods",
                    type -> EVENT_METHODS.keySet().stream().anyMatch(type::isEquivalentTo))))
        .because("an event time without its event method could be made anywhere")
        .check(CLASSES);
  }

  @Test
  void anEventTimeIsMadeOnlyByItsEventMethod() {
    EVENT_METHODS.forEach((type, methods) ->
        constructors()
            .that()
            .areDeclaredIn(type)
            .should(beUsedOnlyBy(methods))
            .because("a moment of an event is recorded only when the event happens")
            .check(CLASSES));
  }

  @Test
  void aWriteOnceFieldHasOneWriter() {
    fields()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(ENTITY)
        .and()
        .areNotStatic()
        .and(describe("hold a value fixed once", ArchitectureTest::isWriteOnce))
        .should(BE_WRITTEN_BY_AT_MOST_ONE_CODE_UNIT)
        .because("a second writer could overwrite a value fixed at creation or at its event")
        .check(CLASSES);
  }

  @Test
  void aFieldOfTheDomainIsWrittenOnlyByItsOwnClass() {
    fields()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(ENTITY)
        .should(BE_WRITTEN_ONLY_BY_THEIR_OWN_CLASS)
        .because("state changes only through the behavior of the class that holds it")
        .check(CLASSES);
  }

  @Test
  void versionHasNoWriter() {
    fields()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(ENTITY)
        .and()
        .haveName("version")
        .should(BE_WRITTEN_BY_NO_CODE)
        .because("only Hibernate writes the version, through reflection")
        .check(CLASSES);
  }

  @Test
  void aDomainMethodTakesAtMostOneInstant() {
    codeUnits()
        .that()
        .areDeclaredInClassesThat()
        .resideInAPackage(ENTITY)
        .should(TAKE_AT_MOST_ONE_INSTANT)
        .because("the moments of one operation come from one now")
        .check(CLASSES);
  }

  // Each event time and the methods that record its event; a later event adds its row.
  private static final Map<Class<? extends EventTime>, Set<String>> EVENT_METHODS =
      Map.of(
          RegisteredAt.class, Set.of("User.register"),
          PasswordChangedAt.class, Set.of("User.register", "User.changePassword"),
          IssuedAt.class, Set.of("Card.issue"),
          ClosedAt.class, Set.of("Card.close"));

  // Every password change sets it again, so it is the one event time that is not write-once.
  private static final Set<String> REWRITTEN_EVENT_TIMES = Set.of("passwordChangedAt");

  private static final Set<String> WRITE_ONCE_TYPES =
      Set.of(
          IdempotencyKey.class.getName(),
          CardNumber.class.getName(),
          ExpiryDate.class.getName(),
          Username.class.getName());

  private static final Set<String> WRITE_ONCE_NAMES = Set.of("lastFour", "initialBalance");

  private static boolean isWriteOnce(JavaField field) {
    JavaClass type = field.getRawType();
    boolean identifier =
        type.getPackageName().equals(ENTITY) && type.getSimpleName().endsWith("Id");
    boolean eventTime =
        type.isAssignableTo(EventTime.class) && !REWRITTEN_EVENT_TIMES.contains(field.getName());
    return identifier
        || eventTime
        || WRITE_ONCE_TYPES.contains(type.getName())
        || WRITE_ONCE_NAMES.contains(field.getName());
  }

  // Calls and constructor references alike: IssuedAt::new hands the constructor to anyone.
  private static ArchCondition<JavaConstructor> beUsedOnlyBy(Set<String> methods) {
    return new ArchCondition<>(
        "be called or referenced only by " + String.join(" or ", methods) + " or a converter") {
      @Override
      public void check(JavaConstructor constructor, ConditionEvents events) {
        constructor.getAccessesToSelf().stream()
            .filter(access -> {
              JavaCodeUnit origin = access.getOrigin();
              return !methods.contains(origin.getOwner().getSimpleName() + "." + origin.getName())
                  && !origin.getOwner().isAssignableTo(AttributeConverter.class);
            })
            .forEach(access ->
                events.add(SimpleConditionEvent.violated(access, access.getDescription())));
      }
    };
  }

  private static Set<JavaCodeUnit> writersOf(JavaField field) {
    return field.getAccessesToSelf().stream()
        .filter(access -> access.getAccessType() == JavaFieldAccess.AccessType.SET)
        .map(JavaFieldAccess::getOrigin)
        .collect(Collectors.toSet());
  }

  private static String namesOf(Set<JavaCodeUnit> writers) {
    return writers.stream()
        .map(JavaCodeUnit::getFullName)
        .sorted()
        .collect(Collectors.joining(", "));
  }

  // A field initializer is compiled into every constructor, so it counts as one writer per
  // constructor.
  private static final ArchCondition<JavaField> BE_WRITTEN_BY_AT_MOST_ONE_CODE_UNIT =
      new ArchCondition<>("be written by at most one method or constructor") {
        @Override
        public void check(JavaField field, ConditionEvents events) {
          Set<JavaCodeUnit> writers = writersOf(field);
          if (writers.size() > 1) {
            events.add(
                SimpleConditionEvent.violated(
                    field, field.getFullName() + " is written by " + namesOf(writers)));
          }
        }
      };

  private static final ArchCondition<JavaField> BE_WRITTEN_ONLY_BY_THEIR_OWN_CLASS =
      new ArchCondition<>("be written only by their own class") {
        @Override
        public void check(JavaField field, ConditionEvents events) {
          writersOf(field).stream()
              .filter(writer -> !writer.getOwner().equals(field.getOwner()))
              .forEach(writer ->
                  events.add(
                      SimpleConditionEvent.violated(
                          field, field.getFullName() + " is written by " + writer.getFullName())));
        }
      };

  private static final ArchCondition<JavaField> BE_WRITTEN_BY_NO_CODE =
      new ArchCondition<>("be written by no code") {
        @Override
        public void check(JavaField field, ConditionEvents events) {
          Set<JavaCodeUnit> writers = writersOf(field);
          if (!writers.isEmpty()) {
            events.add(
                SimpleConditionEvent.violated(
                    field, field.getFullName() + " is written by " + namesOf(writers)));
          }
        }
      };

  private static final ArchCondition<JavaClass> DEPEND_ON_NO_OTHER_SERVICE =
      new ArchCondition<>("depend on no other @Service") {
        @Override
        public void check(JavaClass service, ConditionEvents events) {
          service.getDirectDependenciesFromSelf().stream()
              .map(Dependency::getTargetClass)
              .filter(target -> !target.equals(service))
              .filter(target -> target.isAnnotatedWith(Service.class))
              .distinct()
              .forEach(other ->
                  events.add(
                      SimpleConditionEvent.violated(
                          service, service.getName() + " depends on " + other.getName())));
        }
      };

  // The bytecode's exception table, so try-with-resources and finally count as well.
  private static final ArchCondition<JavaCodeUnit> HAVE_NO_TRY_CATCH_BLOCK =
      new ArchCondition<>("have no try/catch block") {
        @Override
        public void check(JavaCodeUnit codeUnit, ConditionEvents events) {
          if (!codeUnit.getTryCatchBlocks().isEmpty()) {
            events.add(
                SimpleConditionEvent.violated(
                    codeUnit, codeUnit.getFullName() + " has a try/catch block"));
          }
        }
      };

  private static final ArchCondition<JavaCodeUnit> TAKE_AT_MOST_ONE_INSTANT =
      new ArchCondition<>("take at most one Instant") {
        @Override
        public void check(JavaCodeUnit codeUnit, ConditionEvents events) {
          long instants =
              codeUnit.getRawParameterTypes().stream()
                  .filter(type -> type.isEquivalentTo(Instant.class))
                  .count();
          if (instants > 1) {
            events.add(
                SimpleConditionEvent.violated(
                    codeUnit, codeUnit.getFullName() + " takes " + instants + " Instants"));
          }
        }
      };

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

  // The return type and every parameter type, with their type arguments: List<Card> names Card.
  private static ArchCondition<JavaMethod> nameNoTypeOf(String packageName) {
    return new ArchCondition<>("name no type of " + packageName + " in its signature") {
      @Override
      public void check(JavaMethod method, ConditionEvents events) {
        Stream.concat(Stream.of(method.getReturnType()), method.getParameterTypes().stream())
            .flatMap(type -> type.getAllInvolvedRawTypes().stream())
            .filter(type -> type.getPackageName().equals(packageName))
            .distinct()
            .forEach(type ->
                events.add(
                    SimpleConditionEvent.violated(
                        method, method.getFullName() + " names " + type.getName())));
      }
    };
  }
}
