import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, expect, it, vi } from "vitest";

import { activeSessionQueryKey } from "@/entities/session";
import { StartLightButton } from "@/features/create-session";
import { JoinSessionButton } from "@/features/join-session";
import { LightFormPage } from "@/pages/light-form";

const { fetchMock } = vi.hoisted(() => ({ fetchMock: vi.fn() }));
vi.mock("@/shared/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/shared/api")>();
  return { ...actual, apiClient: actual.createApiClient({ fetch: fetchMock }) };
});

const session = (id: string) => ({
  createdAt: "2026-09-05T00:00:00Z",
  expiresAt: "2026-09-12T00:00:00Z",
  id,
  invitationCode: "INV-B",
  myRole: "A",
  status: "collecting",
});

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { headers: { "content-type": "application/json" }, status });

beforeEach(() => {
  fetchMock.mockReset();
  sessionStorage.clear();
});

it.each([
  { action: "새로 시작하기", first: "가볍게 맞춰보기", home: <StartLightButton /> },
  { action: "새 초대에 참여하기", first: "참여하고 시작하기", home: <JoinSessionButton code="INV-B" /> },
  { action: "이어서 하기", first: "가볍게 맞춰보기", home: <StartLightButton /> },
])("$action opens the questions of that session, not of an older cached one", async ({ action, first, home }) => {
  const current = action === "이어서 하기" ? "session-current" : "session-new";
  fetchMock.mockImplementation(async (request: Request) => {
    const { pathname } = new URL(request.url);
    if (request.method === "POST") return json(session("session-new"));
    if (pathname.endsWith("/me/session")) return json(session("session-current"));
    if (pathname.endsWith("/status")) return json({ meCompleted: false });
    return json({ code: "ANY", title: "실패" }, 404);
  });
  const queryClient = new QueryClient({
    defaultOptions: { mutations: { retry: false }, queries: { retry: false } },
  });
  queryClient.setQueryData(activeSessionQueryKey, session("session-old"));
  const user = userEvent.setup();
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <Routes>
          <Route element={home} path="/" />
          <Route element={<LightFormPage />} path="/light/:step" />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );

  await user.click(screen.getByRole("button", { name: first }));
  await user.click(await screen.findByRole("button", { name: action }));

  const inputPaths = () =>
    fetchMock.mock.calls
      .map(([request]) => new URL((request as Request).url).pathname)
      .filter((path) => path.endsWith("/me/input"));
  await waitFor(() => expect(inputPaths()).toContain(`/api/v1/light/sessions/${current}/me/input`));
  await screen.findByRole("alert");

  expect(sessionStorage.getItem("activeSessionId")).toBe(current);
  expect(inputPaths().filter((path) => path.includes("session-old"))).toEqual([]);
});
