package com.mirisallim.light.web;

import com.mirisallim.light.application.LightContent.TypeCopy;

public record TypeView(
    String typeCode,
    String typeName,
    String typeDescription,
    String recommendation,
    String time,
    String timeLabel,
    String timeDescription,
    String mgmt,
    String mgmtLabel,
    String mgmtDescription) {

  static TypeView from(TypeCopy copy) {
    return new TypeView(
        copy.typeCode(),
        copy.typeName(),
        copy.typeDescription(),
        copy.recommendation(),
        copy.time(),
        copy.timeLabel(),
        copy.timeDescription(),
        copy.mgmt(),
        copy.mgmtLabel(),
        copy.mgmtDescription());
  }
}
