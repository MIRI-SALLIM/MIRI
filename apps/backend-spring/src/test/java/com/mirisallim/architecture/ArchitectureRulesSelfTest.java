package com.mirisallim.architecture;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.mirisallim.archfixture.common.UsesDeep;
import com.mirisallim.archfixture.common.UsesIdentity;
import com.mirisallim.archfixture.common.UsesLight;
import com.mirisallim.archfixture.light.domain.HibernateUsingDomain;
import com.mirisallim.archfixture.light.domain.JpaUsingDomain;
import com.mirisallim.archfixture.light.domain.SpringUsingDomain;
import com.mirisallim.archfixture.light.web.TouchesPersistence;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ArchitectureRulesSelfTest {

  private static final String ROOT = "com.mirisallim.archfixture";
  private static final String CLEAN_ROOT = ROOT + ".clean";

  static Stream<Arguments> violations() {
    return Stream.of(
        arguments(ArchitectureRules.domainIsFrameworkFree(ROOT), SpringUsingDomain.class),
        arguments(ArchitectureRules.domainIsFrameworkFree(ROOT), JpaUsingDomain.class),
        arguments(ArchitectureRules.domainIsFrameworkFree(ROOT), HibernateUsingDomain.class),
        arguments(ArchitectureRules.webDoesNotTouchPersistence(ROOT), TouchesPersistence.class),
        arguments(
            ArchitectureRules.lightDoesNotUseIdentity(ROOT),
            com.mirisallim.archfixture.light.UsesIdentity.class),
        arguments(ArchitectureRules.commonDoesNotDependOnFeatures(ROOT), UsesLight.class),
        arguments(ArchitectureRules.commonDoesNotDependOnFeatures(ROOT), UsesIdentity.class),
        arguments(ArchitectureRules.commonDoesNotDependOnFeatures(ROOT), UsesDeep.class));
  }

  @ParameterizedTest(name = "[{index}] rejects {1}")
  @MethodSource("violations")
  void eachRuleFailsOnItsViolatingFixture(ArchRule rule, Class<?> fixture) {
    JavaClasses classes = new ClassFileImporter().importClasses(fixture);

    assertThatThrownBy(() -> rule.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(fixture.getName());
  }

  @Test
  void eachRulePassesOnCleanFixture() {
    JavaClasses classes = new ClassFileImporter().importPackages(CLEAN_ROOT);
    List<ArchRule> rules =
        List.of(
            ArchitectureRules.domainIsFrameworkFree(CLEAN_ROOT),
            ArchitectureRules.webDoesNotTouchPersistence(CLEAN_ROOT),
            ArchitectureRules.lightDoesNotUseIdentity(CLEAN_ROOT),
            ArchitectureRules.commonDoesNotDependOnFeatures(CLEAN_ROOT));

    rules.forEach(rule -> assertThatCode(() -> rule.check(classes)).doesNotThrowAnyException());
  }
}
