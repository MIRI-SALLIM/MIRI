package com.mirisallim.identity.web.security;

import com.mirisallim.identity.application.IdentityProperties;
import com.mirisallim.identity.application.IdentityProperties.Kakao;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistration.ClientSettings;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

// Not a bean on purpose: a ClientRegistrationRepository bean makes Boot add an in-memory store
// that would keep Kakao tokens.
final class KakaoClientConfig {

  static final String REGISTRATION_ID = "kakao";

  private KakaoClientConfig() {}

  static ClientRegistration registration(IdentityProperties properties) {
    Kakao kakao = properties.kakao();
    return ClientRegistration.withRegistrationId(REGISTRATION_ID)
        .clientId(kakao.clientId())
        .clientSecret(kakao.clientSecret())
        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
        // The configured origin, not the request's Host, which a proxy may rewrite.
        .redirectUri(properties.publicAppOrigin() + UserSecurityConfig.LOGIN_CALLBACK)
        .scope("profile_nickname", "profile_image")
        .authorizationUri(kakao.authorizationUri())
        .tokenUri(kakao.tokenUri())
        .userInfoUri(kakao.userInfoUri())
        .userNameAttributeName("id")
        .clientSettings(ClientSettings.builder().requireProofKey(true).build())
        .build();
  }
}
