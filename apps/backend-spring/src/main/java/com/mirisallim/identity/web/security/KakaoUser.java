package com.mirisallim.identity.web.security;

import com.mirisallim.identity.application.KakaoProfile;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.user.OAuth2User;

record KakaoUser(KakaoProfile profile) implements OAuth2User {

  @Override
  public Map<String, Object> getAttributes() {
    return Map.of();
  }

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of();
  }

  @Override
  public String getName() {
    return profile.providerUserId();
  }
}
