import { apiClient, createIdempotencyKey, requestApi, type LightComponents } from "@/shared/api";

export type SubmittedLightForm = LightComponents["schemas"]["SubmitResponse"];

export const submitLightForm = (sessionId: string): Promise<SubmittedLightForm> =>
  requestApi(
    apiClient.POST("/api/v1/light/sessions/{id}/me/submit", {
      params: { header: { "Idempotency-Key": createIdempotencyKey() }, path: { id: sessionId } },
    }),
  );
