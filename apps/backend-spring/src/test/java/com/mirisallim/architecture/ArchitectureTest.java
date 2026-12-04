package com.mirisallim.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "com.mirisallim", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  private static final String ROOT = "com.mirisallim";

  @ArchTest
  static final ArchRule domainIsFrameworkFree = ArchitectureRules.domainIsFrameworkFree(ROOT);

  @ArchTest
  static final ArchRule webDoesNotTouchPersistence =
      ArchitectureRules.webDoesNotTouchPersistence(ROOT);

  @ArchTest
  static final ArchRule lightDoesNotUseIdentity = ArchitectureRules.lightDoesNotUseIdentity(ROOT);

  @ArchTest
  static final ArchRule commonDoesNotDependOnFeatures =
      ArchitectureRules.commonDoesNotDependOnFeatures(ROOT);
}
