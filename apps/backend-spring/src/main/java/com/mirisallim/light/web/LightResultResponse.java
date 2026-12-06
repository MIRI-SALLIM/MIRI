package com.mirisallim.light.web;

import io.swagger.v3.oas.annotations.media.DiscriminatorMapping;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(
    oneOf = {WaitingResultResponse.class, ReadyResultResponse.class},
    discriminatorProperty = "status",
    discriminatorMapping = {
      @DiscriminatorMapping(value = "waiting", schema = WaitingResultResponse.class),
      @DiscriminatorMapping(value = "ready", schema = ReadyResultResponse.class)
    })
public sealed interface LightResultResponse permits WaitingResultResponse, ReadyResultResponse {}
