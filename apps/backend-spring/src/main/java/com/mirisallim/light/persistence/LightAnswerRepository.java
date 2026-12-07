package com.mirisallim.light.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LightAnswerRepository
    extends JpaRepository<LightAnswerEntity, LightAnswerEntity.Key> {

  List<LightAnswerEntity> findByIdParticipantId(UUID participantId);
}
