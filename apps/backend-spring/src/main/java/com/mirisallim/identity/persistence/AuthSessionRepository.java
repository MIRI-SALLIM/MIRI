package com.mirisallim.identity.persistence;

import java.time.Instant;
import java.util.Optional;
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

  @Modifying
  @Query("delete from AuthSessionEntity s where s.tokenHash = :tokenHash")
  int deleteByTokenHash(String tokenHash);

  @Modifying
  @Query("delete from AuthSessionEntity s where s.expiresAt <= :now")
  int deleteExpired(Instant now);
}
