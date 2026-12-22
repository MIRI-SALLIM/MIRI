package com.mirisallim.identity.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

// Read only. UserStore writes the row so that concurrent first logins meet in one upsert.
@Entity
@Table(name = "users")
public class UserEntity {

  @Id private UUID id;

  private String provider;

  private String providerUserId;

  private @Nullable String displayName;

  private @Nullable String profileImageUrl;

  private Instant createdAt;

  protected UserEntity() {}

  public UUID getId() {
    return id;
  }

  public String getProvider() {
    return provider;
  }

  public String getProviderUserId() {
    return providerUserId;
  }

  public @Nullable String getDisplayName() {
    return displayName;
  }

  public @Nullable String getProfileImageUrl() {
    return profileImageUrl;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
