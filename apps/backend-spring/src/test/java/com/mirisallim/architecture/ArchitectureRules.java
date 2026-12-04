package com.mirisallim.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.lang.ArchRule;

final class ArchitectureRules {

  private ArchitectureRules() {}

  static ArchRule domainIsFrameworkFree(String root) {
    return noClasses()
        .that()
        .resideInAPackage(root + "..domain..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("org.springframework..", "jakarta.persistence..", "org.hibernate..")
        .allowEmptyShould(true);
  }

  static ArchRule webDoesNotTouchPersistence(String root) {
    return noClasses()
        .that()
        .resideInAPackage(root + "..web..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage(root + "..persistence..")
        .allowEmptyShould(true);
  }

  static ArchRule lightDoesNotUseIdentity(String root) {
    return noClasses()
        .that()
        .resideInAPackage(root + ".light..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage(root + ".identity..")
        .allowEmptyShould(true);
  }

  static ArchRule commonDoesNotDependOnFeatures(String root) {
    return noClasses()
        .that()
        .resideInAPackage(root + ".common..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(root + ".light..", root + ".identity..", root + ".deep..")
        .allowEmptyShould(true);
  }
}
