package com.mirisallim.identity.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.util.List;

// A local stand-in for kauth.kakao.com and kapi.kakao.com.
final class KakaoStub {

  static final String ACCESS_TOKEN = "stub-access-token-5f1c";
  static final String REFRESH_TOKEN = "stub-refresh-token-9a2e";

  private static final String TOKEN_PATH = "/oauth/token";
  private static final String USER_PATH = "/v2/user/me";

  private final WireMockServer server = new WireMockServer(wireMockConfig().dynamicPort());

  void start() {
    server.start();
  }

  String url(String path) {
    return server.baseUrl() + path;
  }

  void reset() {
    server.resetAll();
  }

  void issuesTokens() {
    tokenResponds(
        200,
        """
        {"token_type":"bearer","access_token":"%s","expires_in":21599,
         "refresh_token":"%s","refresh_token_expires_in":5183999,
         "scope":"profile_image profile_nickname"}
        """
            .formatted(ACCESS_TOKEN, REFRESH_TOKEN));
  }

  void tokenResponds(int status, String body) {
    tokenResponds(status, body, 0);
  }

  void tokenResponds(int status, String body, int delayMillis) {
    server.stubFor(
        post(urlPathEqualTo(TOKEN_PATH))
            .willReturn(
                aResponse()
                    .withStatus(status)
                    .withHeader("Content-Type", "application/json;charset=UTF-8")
                    .withBody(body)
                    .withFixedDelay(delayMillis)));
  }

  void userResponds(int status, String body) {
    userResponds(status, body, 0);
  }

  void userResponds(int status, String body, int delayMillis) {
    server.stubFor(
        get(urlPathEqualTo(USER_PATH))
            .willReturn(
                aResponse()
                    .withStatus(status)
                    .withHeader("Content-Type", "application/json;charset=UTF-8")
                    .withBody(body)
                    .withFixedDelay(delayMillis)));
  }

  void tokenRespondsWithBrokenContentType() {
    server.stubFor(
        post(urlPathEqualTo(TOKEN_PATH))
            .willReturn(aResponse().withHeader("Content-Type", "broken").withBody("{}")));
  }

  void userRespondsWithBrokenContentType() {
    server.stubFor(
        get(urlPathEqualTo(USER_PATH))
            .willReturn(aResponse().withHeader("Content-Type", "broken").withBody("{}")));
  }

  List<LoggedRequest> tokenRequests() {
    return server.findAll(postRequestedFor(urlPathEqualTo(TOKEN_PATH)));
  }

  List<LoggedRequest> userRequests() {
    return server.findAll(getRequestedFor(urlPathEqualTo(USER_PATH)));
  }
}
