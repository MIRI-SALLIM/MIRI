package com.mirisallim.light.persistence;

import com.mirisallim.light.domain.Role;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LightParticipantRepository extends JpaRepository<LightParticipantEntity, UUID> {

  Optional<LightParticipantEntity> findByTokenHash(String tokenHash);

  Optional<LightParticipantEntity> findBySessionIdAndRole(UUID sessionId, Role role);

  boolean existsBySessionIdAndRole(UUID sessionId, Role role);
}
