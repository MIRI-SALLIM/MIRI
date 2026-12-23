import type { LightComponents } from "@/shared/api";

export type LightQuestion = LightComponents["schemas"]["QuestionView"];
export type LightQuestionOption = LightComponents["schemas"]["OptionView"];
export type LightQuestionSet = LightComponents["schemas"]["QuestionSetResponse"];

export const LIGHT_QUESTION_VERSION = "light-v1";
