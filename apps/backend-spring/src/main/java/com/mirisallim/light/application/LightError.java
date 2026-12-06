package com.mirisallim.light.application;

import com.mirisallim.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum LightError implements ErrorCode {
  PARTICIPANT_UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "참여 정보를 확인할 수 없습니다. 링크로 다시 들어와 주세요."),
  LIGHT_SESSION_NOT_FOUND(HttpStatus.NOT_FOUND, "진단 세션을 찾을 수 없습니다."),
  INVITATION_UNAVAILABLE(HttpStatus.NOT_FOUND, "사용할 수 없는 초대 코드입니다."),
  QUESTION_SET_NOT_FOUND(HttpStatus.NOT_FOUND, "질문 세트를 찾을 수 없습니다."),
  SELF_INVITATION(HttpStatus.CONFLICT, "내가 만든 초대에는 참여할 수 없습니다."),
  LIGHT_SLOT_TAKEN(HttpStatus.CONFLICT, "이미 다른 사람이 참여한 초대입니다."),
  INPUT_LOCKED(HttpStatus.CONFLICT, "제출한 뒤에는 답을 바꿀 수 없습니다."),
  NUDGE_TARGET_UNAVAILABLE(HttpStatus.CONFLICT, "알림을 보낼 상대가 없습니다."),
  SESSION_EXPIRED(HttpStatus.GONE, "기간이 끝난 진단 세션입니다."),
  NUDGE_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "알림은 24시간에 한 번만 보낼 수 있습니다.");

  private final HttpStatus status;
  private final String title;

  LightError(HttpStatus status, String title) {
    this.status = status;
    this.title = title;
  }

  @Override
  public String code() {
    return name();
  }

  @Override
  public HttpStatus status() {
    return status;
  }

  @Override
  public String title() {
    return title;
  }
}
