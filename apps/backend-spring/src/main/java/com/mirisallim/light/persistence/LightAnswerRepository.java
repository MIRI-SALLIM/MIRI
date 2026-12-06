package com.mirisallim.light.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LightAnswerRepository
    extends JpaRepository<LightAnswerEntity, LightAnswerEntity.Key> {}
