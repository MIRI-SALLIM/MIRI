import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { JoinSessionButton } from "./JoinSessionButton";

const { fetchMock } = vi.hoisted(() => ({ fetchMock: vi.fn() }));

vi.mock("@/shared/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/shared/api")>();

  return { ...actual, apiClient: actual.createApiClient({ fetch: fetchMock }) };
});

const joinedSession = {
  createdAt: "2026-08-17T00:00:00Z",
  expiresAt: "2026-08-19T00:00:00Z",
  id: "session-a",
  invitationCode: "INV-A",
  myRole: "invitee",
  status: "in_progress",
};

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    headers: { "content-type": "application/json" },
    status,
  });
}

function respondWith({
  join = () => jsonResponse(joinedSession),
  me = () => jsonResponse({ code: "PARTICIPANT_UNAUTHORIZED", title: "없음" }, 401),
}: { join?: () => Response; me?: () => Response } = {}) {
  fetchMock.mockImplementation(async (request: Request) =>
    request.method === "POST" ? join() : me(),
  );
}

const requests = (method: string) =>
  fetchMock.mock.calls.map(([request]) => request as Request).filter((request) => request.method === method);

function renderButton() {
  const queryClient = new QueryClient({
    defaultOptions: { mutations: { retry: false }, queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/invite/INV-A"]}>
        <Routes>
          <Route element={<JoinSessionButton code="INV-A" />} path="/invite/:code" />
          <Route element={<h1>라이트 질문</h1>} path="/light/1" />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const clickJoin = (user: ReturnType<typeof userEvent.setup>) =>
  user.click(screen.getByRole("button", { name: "참여하고 시작하기" }));

beforeEach(() => {
  fetchMock.mockReset();
  sessionStorage.clear();
  respondWith();
});

describe("JoinSessionButton", () => {
  it("reuses the logical join key after a lost response without checking the session again", async () => {
    let attempts = 0;
    respondWith({
      join: () => {
        attempts += 1;
        if (attempts === 1) throw new TypeError("response lost");
        return jsonResponse(joinedSession);
      },
    });
    const user = userEvent.setup();
    renderButton();

    await clickJoin(user);
    expect(
      await screen.findByText("참여하지 못했어요. 잠시 후 다시 시도해 주세요."),
    ).toBeInTheDocument();
    expect(requests("POST")).toHaveLength(1);
    expect(sessionStorage.length).toBe(0);

    await clickJoin(user);
    expect(await screen.findByRole("heading", { name: "라이트 질문" })).toBeInTheDocument();
    const [first, retry] = requests("POST");
    expect(first.headers.get("Idempotency-Key")).toBeTruthy();
    expect(retry.headers.get("Idempotency-Key")).toBe(first.headers.get("Idempotency-Key"));
    expect(requests("GET")).toHaveLength(1);
    expect(sessionStorage.length).toBe(1);
    expect(sessionStorage.getItem("activeSessionId")).toBe("session-a");
  });

  it("joins without a nickname, sends an idempotency key, and stores only the public session id", async () => {
    const user = userEvent.setup();
    renderButton();

    expect(screen.queryByLabelText("닉네임")).not.toBeInTheDocument();

    await clickJoin(user);

    expect(await screen.findByRole("heading", { name: "라이트 질문" })).toBeInTheDocument();
    expect(sessionStorage.getItem("activeSessionId")).toBe("session-a");
    expect(sessionStorage.length).toBe(1);

    const [request] = requests("POST");
    expect(new URL(request.url).pathname).toBe("/api/v1/light/invitations/INV-A/join");
    expect(request.headers.get("Idempotency-Key")).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
    );
    expect(await request.text()).toBe("");
  });

  it("warns before replacing another session and joins only after confirmation", async () => {
    respondWith({
      me: () => jsonResponse({ ...joinedSession, id: "session-old", invitationCode: "INV-OLD" }),
    });
    const user = userEvent.setup();
    renderButton();

    await clickJoin(user);

    expect(
      await screen.findByText("이 브라우저에 진행 중인 3분 모드가 있어요."),
    ).toBeInTheDocument();
    expect(requests("POST")).toHaveLength(0);

    await user.click(screen.getByRole("button", { name: "새 초대에 참여하기" }));

    expect(await screen.findByRole("heading", { name: "라이트 질문" })).toBeInTheDocument();
    expect(requests("POST")).toHaveLength(1);
    expect(sessionStorage.getItem("activeSessionId")).toBe("session-a");
  });

  it.each([
    ["SELF_INVITATION", 409, "내가 만든 초대에는 참여할 수 없어요."],
    ["LIGHT_SLOT_TAKEN", 409, "이 초대는 이미 다른 사람이 참여했어요."],
    ["INVITATION_UNAVAILABLE", 404, "이 초대 링크는 더 이상 사용할 수 없어요."],
    ["RATE_LIMITED", 429, "요청이 많아요. 잠시 후 다시 시도해 주세요."],
  ])("explains %s", async (code, status, message) => {
    respondWith({ join: () => jsonResponse({ code, title: "실패" }, status) });
    const user = userEvent.setup();
    renderButton();

    await clickJoin(user);

    expect(await screen.findByText(message)).toBeInTheDocument();
  });
});
