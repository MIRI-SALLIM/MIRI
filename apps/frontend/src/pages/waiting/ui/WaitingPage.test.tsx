import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { activeSessionQueryKey } from "@/entities/session";
import { lightResultQueryKey } from "@/features/get-light-result";

import { WaitingPage } from "./WaitingPage";

const { fetchMock } = vi.hoisted(() => ({ fetchMock: vi.fn() }));

vi.mock("@/shared/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/shared/api")>();

  return { ...actual, apiClient: actual.createApiClient({ fetch: fetchMock }) };
});

const activeSession = {
  createdAt: "2026-08-17T00:00:00Z",
  id: "session-a",
  invitationCode: "INV-A",
  expiresAt: "2026-08-19T00:00:00Z",
  myRole: "creator",
  status: "in_progress",
};

function sessionStatus(overrides: Record<string, unknown> = {}) {
  return {
    expiresAt: "2026-08-19T12:00:00Z",
    meCompleted: true,
    partnerCompleted: false,
    partnerJoined: false,
    ...overrides,
  };
}

function jsonResponse(body: unknown, status: number) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" },
  });
}

function errorResponse(code: string, status: number) {
  return jsonResponse({ code, title: "실패" }, status);
}

function respondWith({
  me = () => jsonResponse(activeSession, 200),
  status = () => jsonResponse(sessionStatus(), 200),
}: {
  me?: () => Response | Promise<Response>;
  status?: () => Response;
}) {
  fetchMock.mockImplementation(async (request: Request) => {
    const { pathname } = new URL(request.url);

    if (pathname.endsWith("/status")) {
      return status();
    }

    if (pathname === "/api/v1/light/me/session") {
      return me();
    }

    throw new Error(`unexpected request: ${pathname}`);
  });
}

function statusCallCount() {
  return fetchMock.mock.calls.filter(([request]) =>
    new URL((request as Request).url).pathname.endsWith("/status"),
  ).length;
}

/**
 * @testing-library/dom 10.4.1의 `jestFakeTimersAreEnabled`는 `jest`만 감지해서
 * vitest 가짜 타이머 아래에서는 `findBy*`/`waitFor`가 스스로 타이머를 못 돌린다.
 * 그래서 타이머가 필요한 테스트는 직접 흘려보낸다.
 */
async function flush(milliseconds = 0) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(milliseconds);
  });
}

function createTestQueryClient() {
  return new QueryClient({
    defaultOptions: { mutations: { retry: false }, queries: { retry: false } },
  });
}

function renderWaiting(queryClient = createTestQueryClient()) {
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/waiting/session-a"]}>
        <Routes>
          <Route element={<WaitingPage />} path="/waiting/:sessionId" />
          <Route element={<h1>라이트 결과</h1>} path="/result/light/:sessionId" />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  sessionStorage.clear();
  localStorage.clear();
  fetchMock.mockReset();
  respondWith({});
});

afterEach(() => {
  vi.useRealTimers();
});

describe("WaitingPage", () => {
  it("offers the invitation link again while the partner has not joined", async () => {
    const user = userEvent.setup();
    renderWaiting();

    expect(await screen.findByText("아직 상대가 들어오지 않았어요")).toBeInTheDocument();
    expect(screen.getByText(/내 입력은 제출되어 이제 수정할 수 없어요\./)).toBeInTheDocument();
    expect(screen.getByText("이 세션은 7일 후 자동으로 삭제돼요.")).toBeInTheDocument();
    expect(await screen.findByRole("button", { name: "초대 링크 복사" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "알림 보내기" })).not.toBeInTheDocument();
    expect(screen.getByRole("img", { name: "잠긴 결과 미리보기" })).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "초대 링크 복사" }));
    await expect(navigator.clipboard.readText()).resolves.toContain("/invite/INV-A");
  });

  it("uses the body text contrast token while the invitation link is loading", async () => {
    respondWith({ me: () => new Promise<Response>(() => {}) });

    renderWaiting();

    expect(await screen.findByText("초대 링크를 불러오는 중이에요")).toHaveClass("text-ink-muted");
  });

  it("never offers the invitation link of another cached session", async () => {
    respondWith({ me: () => new Promise<Response>(() => {}) });
    const queryClient = createTestQueryClient();
    queryClient.setQueryData(activeSessionQueryKey, {
      ...activeSession,
      id: "session-old",
      invitationCode: "INV-OLD",
    });

    renderWaiting(queryClient);

    expect(await screen.findByText("초대 링크를 불러오는 중이에요")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "초대 링크 복사" })).not.toBeInTheDocument();
  });

  it("offers the invitation link instead of a nudge after the partner joined", async () => {
    respondWith({ status: () => jsonResponse(sessionStatus({ partnerJoined: true }), 200) });
    renderWaiting();

    expect(await screen.findByText("상대가 답을 고르는 중이에요")).toBeInTheDocument();
    expect(
      screen.getByText(
        "상대가 제출하면 여기에 결과 보기 버튼이 나타나요. 상대가 화면을 닫았다면 초대 링크를 다시 보내 주세요. 참여했던 브라우저에서 열면 이어서 답할 수 있어요.",
      ),
    ).toBeInTheDocument();
    expect(await screen.findByRole("button", { name: "초대 링크 복사" })).toBeInTheDocument();
    expect(screen.getByRole("img", { name: "잠긴 결과 미리보기" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "알림 보내기" })).not.toBeInTheDocument();
  });

  it("unlocks the result only when both sides submitted", async () => {
    respondWith({
      status: () => jsonResponse(sessionStatus({ partnerCompleted: true, partnerJoined: true }), 200),
    });

    renderWaiting();

    expect(await screen.findByText("결과가 준비됐어요")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "결과 보기" })).toHaveAttribute(
      "href",
      "/result/light/session-a",
    );
    expect(screen.queryByRole("img", { name: "잠긴 결과 미리보기" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "알림 보내기" })).not.toBeInTheDocument();
  });

  it("drops a cached waiting result once the reveal unlocks", async () => {
    respondWith({
      status: () => jsonResponse(sessionStatus({ partnerCompleted: true, partnerJoined: true }), 200),
    });

    const queryClient = createTestQueryClient();
    queryClient.setQueryData(lightResultQueryKey("session-a"), {
      partnerCompleted: false,
      status: "waiting",
    });

    renderWaiting(queryClient);

    expect(await screen.findByText("결과가 준비됐어요")).toBeInTheDocument();
    expect(queryClient.getQueryData(lightResultQueryKey("session-a"))).toBeUndefined();
  });

  it("reports an expired session", async () => {
    respondWith({ status: () => errorResponse("SESSION_EXPIRED", 410) });

    renderWaiting();

    expect(await screen.findByText("이 세션은 만료됐어요")).toBeInTheDocument();
    expect(screen.queryByRole("img", { name: "잠긴 결과 미리보기" })).not.toBeInTheDocument();
  });

  it("shows the copied feedback for 1.6 seconds", async () => {
    vi.useFakeTimers();
    renderWaiting();
    await flush();
    // 초대 링크 조회는 상태 응답을 받은 다음에야 시작한다.
    await flush();

    // 가짜 타이머 아래에서는 user-event의 내부 대기가 진행되지 않아 fireEvent를 쓴다.
    fireEvent.click(screen.getByRole("button", { name: "초대 링크 복사" }));
    await flush();

    expect(screen.getByRole("button", { name: "복사됨" })).toBeInTheDocument();

    await flush(1_600);

    expect(screen.getByRole("button", { name: "초대 링크 복사" })).toBeInTheDocument();
  });

  it("polls the session status at a slower interval before the partner joins", async () => {
    vi.useFakeTimers();
    renderWaiting();
    await flush();

    expect(screen.getByText("아직 상대가 들어오지 않았어요")).toBeInTheDocument();
    const before = statusCallCount();

    await flush(2_000);

    expect(statusCallCount()).toBe(before + 1);
  });

  it("polls the session status at the fast interval after the partner joins", async () => {
    respondWith({ status: () => jsonResponse(sessionStatus({ partnerJoined: true }), 200) });

    vi.useFakeTimers();
    renderWaiting();
    await flush();

    expect(screen.getByText("상대가 답을 고르는 중이에요")).toBeInTheDocument();
    const before = statusCallCount();

    await flush(1_000);

    expect(statusCallCount()).toBe(before + 1);
  });

  it("switches to the fast interval when the partner joins", async () => {
    let hasJoined = false;
    respondWith({
      status: () => {
        const response = jsonResponse(sessionStatus({ partnerJoined: hasJoined }), 200);
        hasJoined = true;
        return response;
      },
    });

    vi.useFakeTimers();
    renderWaiting();
    await flush();

    const beforeJoin = statusCallCount();
    await flush(2_000);

    expect(screen.getByText("상대가 답을 고르는 중이에요")).toBeInTheDocument();
    expect(statusCallCount()).toBe(beforeJoin + 1);

    const afterJoin = statusCallCount();
    await flush(1_000);

    expect(statusCallCount()).toBe(afterJoin + 1);
  });

  it("stops polling once the result is ready", async () => {
    respondWith({
      status: () => jsonResponse(sessionStatus({ partnerCompleted: true, partnerJoined: true }), 200),
    });

    vi.useFakeTimers();
    renderWaiting();
    await flush();

    expect(screen.getByText("결과가 준비됐어요")).toBeInTheDocument();
    const before = statusCallCount();

    await flush(9_000);

    expect(statusCallCount()).toBe(before);
  });

  describe("after waiting for a long time", () => {
    const joined = () => jsonResponse(sessionStatus({ partnerJoined: true }), 200);

    async function renderPaused() {
      respondWith({ status: joined });
      vi.useFakeTimers();
      renderWaiting();
      await flush();
      await flush(30 * 60_000);
    }

    it("stops after thirty minutes and offers a manual check", async () => {
      await renderPaused();

      expect(screen.getByText("자동 확인을 멈췄어요")).toBeInTheDocument();
      expect(screen.getByText("상대가 답을 고르는 중이에요")).toBeInTheDocument();
      const before = statusCallCount();

      await flush(5 * 60_000);

      expect(statusCallCount()).toBe(before);
    });

    it("checks again at the fast interval after a manual check", async () => {
      await renderPaused();
      const before = statusCallCount();

      fireEvent.click(screen.getByRole("button", { name: "지금 확인하기" }));
      await flush();

      expect(statusCallCount()).toBe(before + 1);
      expect(screen.queryByText("자동 확인을 멈췄어요")).not.toBeInTheDocument();

      await flush(1_000);

      expect(statusCallCount()).toBe(before + 2);
    });

    it("restarts when the tab becomes visible again", async () => {
      await renderPaused();
      const before = statusCallCount();

      fireEvent(document, new Event("visibilitychange", { bubbles: true }));
      await flush();

      expect(statusCallCount()).toBe(before + 1);
      expect(screen.queryByText("자동 확인을 멈췄어요")).not.toBeInTheDocument();
    });

    it("restarts the fast interval when the partner joins", async () => {
      let hasJoined = false;
      respondWith({
        status: () => jsonResponse(sessionStatus({ partnerJoined: hasJoined }), 200),
      });
      vi.useFakeTimers();
      renderWaiting();
      await flush();
      await flush(10 * 60_000);

      hasJoined = true;
      for (let waited = 0; waited < 16_000 && !screen.queryByText("상대가 답을 고르는 중이에요"); waited += 100) {
        await flush(100);
      }
      expect(screen.getByText("상대가 답을 고르는 중이에요")).toBeInTheDocument();
      const before = statusCallCount();

      await flush(1_000);

      expect(statusCallCount()).toBe(before + 1);
    });

    it("does not check a finished session again when the tab becomes visible", async () => {
      respondWith({
        status: () => jsonResponse(sessionStatus({ partnerCompleted: true, partnerJoined: true }), 200),
      });
      vi.useFakeTimers();
      renderWaiting();
      await flush();
      const before = statusCallCount();

      fireEvent(document, new Event("visibilitychange", { bubbles: true }));
      await flush(30 * 60_000);

      expect(statusCallCount()).toBe(before);
      expect(screen.queryByText("자동 확인을 멈췄어요")).not.toBeInTheDocument();
    });
  });
});
