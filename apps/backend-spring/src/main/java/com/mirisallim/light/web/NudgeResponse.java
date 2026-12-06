package com.mirisallim.light.web;

public record NudgeResponse(String status) {

  static NudgeResponse sent() {
    return new NudgeResponse("sent");
  }
}
