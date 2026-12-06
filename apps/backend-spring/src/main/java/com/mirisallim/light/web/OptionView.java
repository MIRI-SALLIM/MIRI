package com.mirisallim.light.web;

import com.mirisallim.light.application.LightContent.Option;

public record OptionView(String label, String value, String description) {

  static OptionView from(Option option) {
    return new OptionView(option.label(), option.value(), option.description());
  }
}
