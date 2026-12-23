package com.mirisallim.identity.web.security;

import com.mirisallim.identity.application.IdentityProperties;
import com.mirisallim.identity.application.IdentityProperties.Kakao;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistration.ClientSettings;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;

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

  // The JDK client, because HttpURLConnection may resend a POST, and the code works only once.
  static ClientHttpRequestFactory requests(Duration timeout) {
    HttpClient client =
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(timeout)
            .build();
    JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
    requests.setReadTimeout(timeout);
    return requests;
  }

  // Spring Security's default client with our timeouts, minus its OAuth error handler: that one
  // throws an exception nobody catches when a 400 answer is not JSON.
  static OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokenClient(
      ClientHttpRequestFactory requests) {
    RestClient restClient =
        RestClient.builder()
            .requestFactory(requests)
            .configureMessageConverters(converters -> {
              converters.addCustomConverter(new FormHttpMessageConverter());
              converters.addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter());
            })
            .build();
    RestClientAuthorizationCodeTokenResponseClient client =
        new RestClientAuthorizationCodeTokenResponseClient();
    client.setRestClient(restClient);
    return request -> {
      try {
        return client.getTokenResponse(request);
      } catch (OAuth2AuthorizationException e) {
        throw e;
      } catch (RuntimeException e) {
        // Spring converts only RestClientException; anything else would end as a bare 500.
        throw new OAuth2AuthorizationException(new OAuth2Error("invalid_token_response"), e);
      }
    };
  }
}
