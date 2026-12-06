package com.mirisallim.light.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface LightSessionRepository extends JpaRepository<LightSessionEntity, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from LightSessionEntity s where s.id = :id")
  Optional<LightSessionEntity> findByIdForUpdate(UUID id);

  Optional<LightSessionEntity> findByCreatorKeyHash(String creatorKeyHash);

  boolean existsByInviteCode(String inviteCode);

  Optional<LightSessionEntity> findByInviteCode(String inviteCode);
}
