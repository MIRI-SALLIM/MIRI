package com.mirisallim.archfixture.light.domain;

import org.springframework.util.Assert;

public class SpringUsingDomain {

  public void check(Object value) {
    Assert.notNull(value, "value");
  }
}
