import type { LightComponents } from "@/shared/api";

export type LightAnswerValue = LightComponents["schemas"]["SaveInputRequest"]["answers"][number];
export type LightInput = LightComponents["schemas"]["SaveInputRequest"];
export type LightInputResponse = LightComponents["schemas"]["InputResponse"];
