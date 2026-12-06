package com.mirisallim.light.persistence;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "light_answers")
public class LightAnswerEntity {

  @Embeddable
  public static class Key implements Serializable {

    private UUID participantId;

    private short questionIndex;

    protected Key() {}

    public Key(UUID participantId, short questionIndex) {
      this.participantId = participantId;
      this.questionIndex = questionIndex;
    }

    public UUID getParticipantId() {
      return participantId;
    }

    public short getQuestionIndex() {
      return questionIndex;
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof Key key
          && questionIndex == key.questionIndex
          && Objects.equals(participantId, key.participantId);
    }

    @Override
    public int hashCode() {
      return Objects.hash(participantId, questionIndex);
    }
  }

  @EmbeddedId private Key id;

  private Short answerValue;

  private Short guessValue;

  protected LightAnswerEntity() {}

  public LightAnswerEntity(Key id, Short answerValue, Short guessValue) {
    this.id = id;
    this.answerValue = answerValue;
    this.guessValue = guessValue;
  }

  public Key getId() {
    return id;
  }

  public Short getAnswerValue() {
    return answerValue;
  }

  public Short getGuessValue() {
    return guessValue;
  }
}
