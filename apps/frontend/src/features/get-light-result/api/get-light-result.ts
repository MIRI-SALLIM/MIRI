import { apiClient, requestApi } from "@/shared/api";
import type { LightResultResponse } from "@/entities/light-result";

export const lightResultQueryKey = (sessionId: string) =>
  ["session", sessionId, "result"] as const;

export const fetchLightResult = (sessionId: string): Promise<LightResultResponse> =>
  requestApi(
    apiClient.GET("/api/v1/light/sessions/{id}/result", {
      params: { path: { id: sessionId } },
    }),
  );
