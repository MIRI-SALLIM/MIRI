package com.mirisallim.light.domain;

import java.util.Locale;
import java.util.Objects;

public record ParticipantType(TimeAxis time, MgmtAxis mgmt) {

  public ParticipantType {
    Objects.requireNonNull(time);
    Objects.requireNonNull(mgmt);
  }

  public String code() {
    return time.name().toLowerCase(Locale.ROOT) + "_" + mgmt.name().toLowerCase(Locale.ROOT);
  }
}
