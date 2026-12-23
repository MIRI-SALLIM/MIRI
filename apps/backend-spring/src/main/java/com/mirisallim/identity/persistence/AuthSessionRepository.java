package com.mirisallim.identity.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AuthSessionRepository extends JpaRepository<AuthSessionEntity, String> {

  @Query(
      """
      select u from AuthSessionEntity s join UserEntity u on u.id = s.userId
      where s.tokenHash = :tokenHash and s.expiresAt > :now
      """)
  Optional<UserEntity> findLiveUser(String tokenHash, Instant now);

  // Not save(): with an assigned id it runs a SELECT first to see whether the row exists.
  @Modifying
  @Query(
      nativeQuery = true,
      value =
          """
          INSERT INTO auth_sessions (token_hash, user_id, issued_at, expires_at)
          VALUES (:tokenHash, :userId, :issuedAt, :expiresAt)
          """)
  void insert(String tokenHash, UUID userId, Instant issuedAt, Instant expiresAt);

  @Modifying
  @Query("delete from AuthSessionEntity s where s.tokenHash = :tokenHash")
  int deleteByTokenHash(String tokenHash);

  @Modifying
  @Query("delete from AuthSessionEntity s where s.expiresAt <= :now")
  int deleteExpired(Instant now);
}
