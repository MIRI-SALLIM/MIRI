package com.mirisallim.archfixture.light.domain;

import org.hibernate.Hibernate;

public class HibernateUsingDomain {

  public boolean loaded(Object value) {
    return Hibernate.isInitialized(value);
  }
}
