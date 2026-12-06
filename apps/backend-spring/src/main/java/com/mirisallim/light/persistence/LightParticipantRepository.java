package com.mirisallim.light.persistence;

import com.mirisallim.light.domain.Role;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface LightParticipantRepository extends JpaRepository<LightParticipantEntity, UUID> {

  Optional<LightParticipantEntity> findByTokenHash(String tokenHash);

  Optional<LightParticipantEntity> findBySessionIdAndRole(UUID sessionId, Role role);

  boolean existsBySessionIdAndRole(UUID sessionId, Role role);

  @Modifying
  @Query(
      """
      update LightParticipantEntity p set p.lastNudgedAt = :now
      where p.id = :senderId and (p.lastNudgedAt is null or p.lastNudgedAt <= :notAfter)
      """)
  int markNudged(UUID senderId, Instant now, Instant notAfter);
}
