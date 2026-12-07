package com.mirisallim.light.application;

import com.mirisallim.common.ratelimit.RateLimitRule;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mirisallim.light")
public record LightProperties(
    Duration sessionTtl,
    boolean cookieSecure,
    RateLimitRule create,
    RateLimitRule invitePerCode,
    RateLimitRule invitePerIp) {}
