import type { LightComponents } from "./index";

type SessionResult = LightComponents["schemas"]["LightResultResponse"];

declare const result: SessionResult;

if (result.status === "waiting") {
  // @ts-expect-error Waiting results must not expose the partner comparison payload.
  void result.result;
}

if (result.status === "ready") {
  void result.result;
}
