import type { paths as LightPaths } from "./light-schema";
import type { paths as LegacyPaths } from "./schema";

export type AllowedMethod = "get" | "post" | "patch" | "delete";

/** Login and Deep, served by the previous backend. */
export const legacyOperations = [
  { method: "get", path: "/api/v1/auth/me" },
  { method: "get", path: "/api/v1/auth/providers" },
  { method: "post", path: "/api/v1/auth/logout" },
  { method: "post", path: "/api/v1/deep/funding/preview" },
  { method: "post", path: "/api/v1/deep/v3/sessions" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/invitation" },
  { method: "post", path: "/api/v1/deep/v3/invitations/{code}/join" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/status" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/me/input" },
  { method: "patch", path: "/api/v1/deep/v3/sessions/{session_id}/me/input" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/me/questions" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/me/submit" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/plan" },
  { method: "patch", path: "/api/v1/deep/v3/sessions/{session_id}/plan" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/plan/confirm" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/result" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/rounds" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/rounds" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/withdraw" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/agreements" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/agreements" },
  { method: "patch", path: "/api/v1/deep/v3/sessions/{session_id}/agreements/{agreement_id}" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/agreements/{agreement_id}/confirm" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/agreements/{agreement_id}/defer" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/guide" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/me" },
  { method: "patch", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/me" },
  { method: "delete", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/me/consent" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/me/consent" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/context" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/explanation" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/explanation" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/complete" },
  { method: "get", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/standards" },
  { method: "post", path: "/api/v1/deep/v3/sessions/{session_id}/meeting/preview" },
] as const satisfies ReadonlyArray<{ method: AllowedMethod; path: keyof LegacyPaths }>;

/** Light, served by the Spring backend. */
export const lightOperations = [
  { method: "post", path: "/api/v1/light/sessions" },
  { method: "get", path: "/api/v1/light/me/session" },
  { method: "get", path: "/api/v1/light/questions" },
  { method: "get", path: "/api/v1/light/invitations/{code}" },
  { method: "post", path: "/api/v1/light/invitations/{code}/join" },
  { method: "get", path: "/api/v1/light/sessions/{id}/me/input" },
  { method: "patch", path: "/api/v1/light/sessions/{id}/me/input" },
  { method: "post", path: "/api/v1/light/sessions/{id}/me/submit" },
  { method: "get", path: "/api/v1/light/sessions/{id}/result" },
  { method: "get", path: "/api/v1/light/sessions/{id}/status" },
] as const satisfies ReadonlyArray<{ method: AllowedMethod; path: keyof LightPaths }>;

export const allowedOperations = [...legacyOperations, ...lightOperations] as const;

export type AllowedOperation = (typeof allowedOperations)[number];
export type AllowedPath = AllowedOperation["path"];

type PickAllowed<Paths, Operation extends { method: AllowedMethod; path: keyof Paths }> = {
  [Path in Operation["path"]]: Pick<
    Paths[Path],
    Extract<Operation, { path: Path }>["method"] & keyof Paths[Path]
  >;
};

export type AllowedPaths = PickAllowed<LegacyPaths, (typeof legacyOperations)[number]> &
  PickAllowed<LightPaths, (typeof lightOperations)[number]>;
