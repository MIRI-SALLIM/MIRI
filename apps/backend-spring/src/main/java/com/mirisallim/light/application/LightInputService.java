package com.mirisallim.light.application;

import com.mirisallim.common.error.CommonError;
import com.mirisallim.light.domain.LightInput;
import com.mirisallim.light.domain.LightQuestionLayout;
import com.mirisallim.light.domain.LightResultCalculator;
import com.mirisallim.light.domain.Role;
import com.mirisallim.light.persistence.LightAnswerEntity;
import com.mirisallim.light.persistence.LightAnswerRepository;
import com.mirisallim.light.persistence.LightParticipantEntity;
import com.mirisallim.light.persistence.LightParticipantRepository;
import com.mirisallim.light.persistence.LightSessionEntity;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Save and submit both lock the session row, so a save racing a submit either lands before the
// submit reads the answers or sees the participant completed and is refused (ADR 0005).
@Service
public class LightInputService {

  private final LightAccess access;
  private final LightParticipantRepository participants;
  private final LightAnswerRepository answers;
  private final LightContent content;
  private final LightResultCalculator calculator;
  private final Clock clock;

  public LightInputService(
      LightAccess access,
      LightParticipantRepository participants,
      LightAnswerRepository answers,
      LightContent content,
      LightResultCalculator calculator,
      Clock clock) {
    this.access = access;
    this.participants = participants;
    this.answers = answers;
    this.content = content;
    this.calculator = calculator;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public LightInput get(AuthenticatedParticipant participant, UUID sessionId) {
    access.requireOwnActive(participant, sessionId, false);
    return inputOf(participant.participantId());
  }

  @Transactional
  public LightInput save(AuthenticatedParticipant participant, UUID sessionId, LightInput input) {
    access.requireOwnActive(participant, sessionId, true);
    if (self(participant).getCompletedAt() != null) {
      throw new LightException(LightError.INPUT_LOCKED);
    }
    LightQuestionLayout layout = content.layout();
    if (!input.fits(layout.questionCount(), layout.optionCount())) {
      throw new LightException(CommonError.VALIDATION_FAILED);
    }
    answers.saveAll(
        IntStream.range(0, layout.questionCount())
            .mapToObj(i ->
                new LightAnswerEntity(
                    new LightAnswerEntity.Key(participant.participantId(), (short) i),
                    toShort(input.answers().get(i)),
                    toShort(input.guesses().get(i))))
            .toList());
    return input;
  }

  @Transactional
  public Instant submit(AuthenticatedParticipant participant, UUID sessionId) {
    LightSessionEntity session = access.requireOwnActive(participant, sessionId, true);
    LightParticipantEntity me = self(participant);
    if (me.getCompletedAt() != null) {
      return me.getCompletedAt();
    }
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    me.complete(now);

    participants
        .findBySessionIdAndRole(sessionId, participant.role().other())
        .filter(partner -> partner.getCompletedAt() != null)
        .ifPresent(partner -> {
          LightInput mine = inputOf(me.getId());
          LightInput theirs = inputOf(partner.getId());
          boolean meIsA = participant.role() == Role.A;
          session.markReady(
              calculator.calculate(content.layout(), meIsA ? mine : theirs, meIsA ? theirs : mine),
              now);
        });
    return now;
  }

  private LightParticipantEntity self(AuthenticatedParticipant participant) {
    return participants
        .findById(participant.participantId())
        .orElseThrow(() -> new LightException(LightError.LIGHT_SESSION_NOT_FOUND));
  }

  private LightInput inputOf(UUID participantId) {
    int questionCount = content.layout().questionCount();
    List<Integer> answerValues = new ArrayList<>(Collections.nCopies(questionCount, null));
    List<Integer> guessValues = new ArrayList<>(Collections.nCopies(questionCount, null));
    for (LightAnswerEntity row : answers.findByIdParticipantId(participantId)) {
      int index = row.getId().getQuestionIndex();
      answerValues.set(index, toInteger(row.getAnswerValue()));
      guessValues.set(index, toInteger(row.getGuessValue()));
    }
    return new LightInput(answerValues, guessValues);
  }

  private static Short toShort(Integer value) {
    return value == null ? null : value.shortValue();
  }

  private static Integer toInteger(Short value) {
    return value == null ? null : value.intValue();
  }
}
