import { apiClient, requestApi, type LightComponents } from "@/shared/api";

import { LIGHT_QUESTION_VERSION } from "@/entities/light-question";

export type ActiveSession = LightComponents["schemas"]["SessionResponse"];
export type LightInput = LightComponents["schemas"]["SaveInputRequest"];
export type LightInputResponse = LightComponents["schemas"]["InputResponse"];
export type LightQuestions = LightComponents["schemas"]["QuestionSetResponse"];

export const getActiveSession = (): Promise<ActiveSession> =>
  requestApi(apiClient.GET("/api/v1/light/me/session"));

export const getLightQuestions = (): Promise<LightQuestions> =>
  requestApi(
    apiClient.GET("/api/v1/light/questions", {
      params: { query: { version: LIGHT_QUESTION_VERSION } },
    }),
  );

export const getLightInput = (sessionId: string): Promise<LightInputResponse> =>
  requestApi(
    apiClient.GET("/api/v1/light/sessions/{id}/me/input", {
      params: { path: { id: sessionId } },
    }),
  );

export const saveLightInput = (sessionId: string, input: LightInput): Promise<LightInputResponse> =>
  requestApi(
    apiClient.PATCH("/api/v1/light/sessions/{id}/me/input", {
      body: input,
      params: { path: { id: sessionId } },
    }),
  );
