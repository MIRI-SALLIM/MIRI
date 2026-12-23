import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { StartLightButton } from "./StartLightButton";

const { fetchMock } = vi.hoisted(() => ({ fetchMock: vi.fn() }));
vi.mock("@/shared/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/shared/api")>();
  return { ...actual, apiClient: actual.createApiClient({ fetch: fetchMock }) };
});

const session = (id: string) => ({
  createdAt: "2026-09-05T00:00:00Z",
  expiresAt: "2026-09-12T00:00:00Z",
  id,
  invitationCode: "INV-A",
  myRole: "creator",
  status: "in_progress",
});

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    headers: { "content-type": "application/json" },
    status,
  });
}

const noSession = () => jsonResponse({ code: "PARTICIPANT_UNAUTHORIZED", title: "없음" }, 401);

function respondWith({
  create = () => jsonResponse(session("session-new"), 201),
  me = noSession,
  status = () => jsonResponse({}, 503),
}: {
  create?: () => Response | Promise<Response>;
  me?: () => Response;
  status?: () => Response;
} = {}) {
  fetchMock.mockImplementation(async (request: Request) => {
    const { pathname } = new URL(request.url);
    if (request.method === "POST") return create();
    if (pathname === "/api/v1/light/me/session") return me();
    if (pathname === "/api/v1/light/sessions/session-old/status") return status();
    throw new Error(`unexpected request: ${request.method} ${pathname}`);
  });
}

const createRequests = () =>
  fetchMock.mock.calls.map(([request]) => request as Request).filter(({ method }) => method === "POST");

function renderButton() {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<StartLightButton />} />
          <Route path="/light/1" element={<h1>질문 시작</h1>} />
          <Route path="/waiting/session-old" element={<h1>기다리는 중</h1>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const clickStart = (user: ReturnType<typeof userEvent.setup>) =>
  user.click(screen.getByRole("button", { name: "가볍게 맞춰보기" }));

beforeEach(() => {
  fetchMock.mockReset();
  sessionStorage.clear();
  respondWith();
});

it("retries session creation with the same key and starts the next operation with a new key", async () => {
  let attempts = 0;
  respondWith({
    create: () => {
      attempts += 1;
      if (attempts === 1) throw new TypeError("response lost");
      return jsonResponse(session("session-new"), 201);
    },
  });
  const user = userEvent.setup();
  const firstView = renderButton();

  await clickStart(user);
  expect(await screen.findByRole("alert")).toHaveTextContent("세션을 시작하지 못했어요");
  expect(createRequests()).toHaveLength(1);
  expect(sessionStorage.length).toBe(0);

  await clickStart(user);
  expect(await screen.findByRole("heading", { name: "질문 시작" })).toBeInTheDocument();
  const keys = () => createRequests().map((request) => request.headers.get("Idempotency-Key"));
  expect(keys()[0]).toBeTruthy();
  expect(keys()[1]).toBe(keys()[0]);
  expect(sessionStorage.length).toBe(1);

  firstView.unmount();
  renderButton();
  await clickStart(user);
  expect(await screen.findByRole("heading", { name: "질문 시작" })).toBeInTheDocument();
  expect(keys()[2]).not.toBe(keys()[0]);
});

describe("when this browser already has a light session", () => {
  const me = () => jsonResponse(session("session-old"));

  it("warns before replacing it and starts only after confirmation", async () => {
    respondWith({ me });
    const user = userEvent.setup();
    renderButton();

    await clickStart(user);

    expect(
      await screen.findByText("이 브라우저에 진행 중인 3분 모드가 있어요."),
    ).toBeInTheDocument();
    expect(
      screen.getByText("새로 시작하면 이전 답과 결과를 다시 볼 수 없어요."),
    ).toBeInTheDocument();
    expect(createRequests()).toHaveLength(0);

    await user.click(screen.getByRole("button", { name: "새로 시작하기" }));

    expect(await screen.findByRole("heading", { name: "질문 시작" })).toBeInTheDocument();
    expect(createRequests()).toHaveLength(1);
    expect(sessionStorage.getItem("activeSessionId")).toBe("session-new");
  });

  it.each([
    { heading: "질문 시작", meCompleted: false },
    { heading: "기다리는 중", meCompleted: true },
  ])("resumes at $heading when meCompleted is $meCompleted", async ({ heading, meCompleted }) => {
    respondWith({ me, status: () => jsonResponse({ meCompleted }) });
    const user = userEvent.setup();
    renderButton();

    await clickStart(user);
    await user.click(await screen.findByRole("button", { name: "이어서 하기" }));

    expect(await screen.findByRole("heading", { name: heading })).toBeInTheDocument();
    expect(createRequests()).toHaveLength(0);
    expect(sessionStorage.getItem("activeSessionId")).toBe("session-old");
  });
});

it.each([401, 410, 503])("starts without a warning when the session check returns %i", async (status) => {
  respondWith({ me: () => jsonResponse({ code: "ANY", title: "실패" }, status) });
  const user = userEvent.setup();
  renderButton();

  await clickStart(user);

  expect(await screen.findByRole("heading", { name: "질문 시작" })).toBeInTheDocument();
  expect(createRequests()).toHaveLength(1);
});
