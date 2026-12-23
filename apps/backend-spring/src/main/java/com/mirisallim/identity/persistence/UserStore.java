package com.mirisallim.identity.persistence;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class UserStore {

  private final JdbcClient jdbc;

  UserStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  // One statement, so two first logins of the same account cannot both insert. DO UPDATE also
  // makes RETURNING yield the existing row's id, which DO NOTHING would not.
  public UUID upsertKakao(
      UUID newId,
      String providerUserId,
      @Nullable String displayName,
      @Nullable String profileImageUrl,
      Instant now) {
    return jdbc.sql(
            """
            INSERT INTO users
                (id, provider, provider_user_id, display_name, profile_image_url, created_at)
            VALUES (:id, 'kakao', :providerUserId, :displayName, :profileImageUrl, :now)
            ON CONFLICT (provider, provider_user_id) DO UPDATE
            SET display_name = EXCLUDED.display_name,
                profile_image_url = EXCLUDED.profile_image_url
            RETURNING id
            """)
        .param("id", newId)
        .param("providerUserId", providerUserId)
        .param("displayName", displayName)
        .param("profileImageUrl", profileImageUrl)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .query(UUID.class)
        .single();
  }
}
