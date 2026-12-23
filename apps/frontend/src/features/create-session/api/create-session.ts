import { apiClient, requestApi, type LightComponents } from "@/shared/api";

export type CreatedSession = LightComponents["schemas"]["SessionResponse"];

/**
 * 무기명 진입이라 요청 본문이 없다. 이름을 받지 않는 것은 설계 스펙 2.3의 요구사항이다.
 */
export const createSession = (idempotencyKey: string): Promise<CreatedSession> =>
  requestApi(
    apiClient.POST("/api/v1/light/sessions", {
      params: { header: { "Idempotency-Key": idempotencyKey } },
    }),
  );
