package com.mirisallim.identity.web.security;

import com.mirisallim.identity.application.KakaoProfile;
import java.math.BigInteger;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.client.RestClient;

final class KakaoUserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

  private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT =
      new ParameterizedTypeReference<>() {};

  private final RestClient kakao;

  KakaoUserService(ClientHttpRequestFactory requests) {
    this.kakao = RestClient.builder().requestFactory(requests).build();
  }

  @Override
  public OAuth2User loadUser(OAuth2UserRequest request) {
    Map<String, Object> body = fetch(request);
    if (body == null) {
      throw invalidResponse(null);
    }
    Map<?, ?> profile = object(object(body.get("kakao_account")).get("profile"));
    return new KakaoUser(
        new KakaoProfile(
            userId(body.get("id")),
            text(profile.get("nickname")),
            text(profile.get("thumbnail_image_url"))));
  }

  private @Nullable Map<String, Object> fetch(OAuth2UserRequest request) {
    try {
      return kakao
          .get()
          .uri(request.getClientRegistration().getProviderDetails().getUserInfoEndpoint().getUri())
          .headers(headers -> headers.setBearerAuth(request.getAccessToken().getTokenValue()))
          .retrieve()
          .body(JSON_OBJECT);
    } catch (RuntimeException e) {
      // Not only RestClientException: a malformed header or token fails with other types.
      throw invalidResponse(e);
    }
  }

  private static String userId(@Nullable Object id) {
    if (id instanceof Integer || id instanceof Long || id instanceof BigInteger) {
      BigInteger number = new BigInteger(id.toString());
      if (number.signum() > 0) {
        return number.toString();
      }
    }
    throw invalidResponse(null);
  }

  // Profile fields are optional: the user may decline to share them.
  private static Map<?, ?> object(@Nullable Object value) {
    return value instanceof Map<?, ?> map ? map : Map.of();
  }

  private static @Nullable String text(@Nullable Object value) {
    return value instanceof String text && !text.isBlank() ? text : null;
  }

  // The fixed text keeps Kakao's response out of the message; the cause is only used to tell an
  // outage from a rejected login.
  private static OAuth2AuthenticationException invalidResponse(@Nullable Exception cause) {
    return new OAuth2AuthenticationException(
        new OAuth2Error("invalid_user_info_response"), "Kakao profile request failed", cause);
  }
}
