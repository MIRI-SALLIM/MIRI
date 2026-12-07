package com.mirisallim.light.domain;

public enum Role {
  A,
  B;

  public Role other() {
    return this == A ? B : A;
  }
}
