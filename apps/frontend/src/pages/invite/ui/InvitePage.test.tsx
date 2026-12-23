import { QueryClient, QueryClientProvider, onlineManager } from "@tanstack/react-query";
import { act, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { InvitePage } from "./InvitePage";

const { fetchMock } = vi.hoisted(() => ({ fetchMock: vi.fn() }));

vi.mock("@/shared/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/shared/api")>();

  return { ...actual, apiClient: actual.createApiClient({ fetch: fetchMock }) };
});

const invitation = {
  duration: "3분",
  expiresAt: "2026-08-19T12:00:00Z",
  mode: "light",
  nickname: "상대방 이름",
};

const joinedSession = {
  createdAt: "2026-08-17T00:00:00Z",
  id: "session-a",
  invitationCode: "INV-A",
  expiresAt: "2026-08-19T00:00:00Z",
  myRole: "invitee",
  status: "in_progress",
};

function jsonResponse(body: unknown, status = 200, headers: Record<string, string> = {}) {
  return new Response(JSON.stringify(body), {
    headers: { "content-type": "application/json", ...headers },
    status,
  });
}

const noSession = () => jsonResponse({ code: "PARTICIPANT_UNAUTHORIZED", title: "없음" }, 401);

const invitationRequestCount = () =>
  fetchMock.mock.calls.filter(([request]) =>
    new URL((request as Request).url).pathname.includes("/invitations/"),
  ).length;

async function reconnect() {
  await act(async () => {
    onlineManager.setOnline(false);
    onlineManager.setOnline(true);
    await new Promise((resolve) => setTimeout(resolve, 50));
  });
}

function respondToInvitation(respond: () => Response) {
  fetchMock.mockImplementation(async (request: Request) =>
    new URL(request.url).pathname === "/api/v1/light/me/session" ? noSession() : respond(),
  );
}

function renderInvite(queryClient = new QueryClient({
    defaultOptions: { mutations: { retry: false }, queries: { retry: false } },
  }), path = "/invite/INV-A") {
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route element={<InvitePage />} path="/invite/:code" />
          <Route element={<h1>라이트 질문</h1>} path="/light/1" />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  onlineManager.setOnline(true);
});

beforeEach(() => {
  fetchMock.mockReset();
  sessionStorage.clear();
  fetchMock.mockImplementation(async (request: Request) => {
    const { pathname } = new URL(request.url);

    if (pathname === "/api/v1/light/me/session") {
      return noSession();
    }

    if (request.method === "GET" && pathname === "/api/v1/light/invitations/INV-A") {
      return jsonResponse(invitation);
    }

    if (request.method === "POST" && pathname === "/api/v1/light/invitations/INV-A/join") {
      return jsonResponse(joinedSession);
    }

    throw new Error(`unexpected request: ${request.method} ${pathname}`);
  });
});

describe("InvitePage", () => {
  it("preserves join recovery when a background preview refetch sees the occupied invitation", async () => {
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
    const keys: (string | null)[] = [];
    let previews = 0;
    fetchMock.mockImplementation(async (request: Request) => {
      if (new URL(request.url).pathname === "/api/v1/light/me/session") return noSession();
      if (request.method === "GET") {
        previews += 1;
        return previews === 1 ? jsonResponse(invitation)
          : jsonResponse({ code: "INVITATION_UNAVAILABLE", title: "없음" }, 404);
      }
      keys.push(request.headers.get("Idempotency-Key"));
      if (keys.length === 1) throw new TypeError("response lost after successful join");
      return jsonResponse(joinedSession);
    });
    const user = userEvent.setup();
    renderInvite(queryClient);
    await user.click(await screen.findByRole("button", { name: "참여하고 시작하기" }));
    expect(await screen.findByText("참여하지 못했어요. 잠시 후 다시 시도해 주세요.")).toBeInTheDocument();
    await act(async () => { await queryClient.invalidateQueries({ queryKey: ["invitation", "INV-A"] }); });
    expect(previews).toBe(2);
    expect(keys).toHaveLength(1);
    await user.click(screen.getByRole("button", { name: "참여하고 시작하기" }));
    expect(await screen.findByRole("heading", { name: "라이트 질문" })).toBeInTheDocument();
    expect(keys).toHaveLength(2);
    expect(keys[1]).toBe(keys[0]);
  });

  it("explains the anonymous partner invitation and simultaneous privacy before joining", async () => {
    renderInvite();

    expect(await screen.findByText("파트너가 함께 해보자고 초대했어요")).toBeInTheDocument();
    expect(screen.getByText("3분 모드")).toBeInTheDocument();
    expect(screen.getByText("예상 소요 3분")).toBeInTheDocument();
    expect(screen.getByText("둘 다 답변을 마치면 결과를 동시에 공개해요.")).toBeInTheDocument();
    expect(screen.getByText("답변은 결과가 준비될 때까지 상대에게 보이지 않아요.")).toBeInTheDocument();
    expect(screen.queryByText("상대방 이름")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "참여하고 시작하기" })).toBeInTheDocument();
  });

  it("explains when the invitation code is no longer available", async () => {
    respondToInvitation(() => jsonResponse({ code: "INVITATION_UNAVAILABLE", title: "없음" }, 404));

    renderInvite();

    expect(await screen.findByText("사용할 수 없는 초대 링크예요")).toBeInTheDocument();
    expect(screen.getByText("초대 코드가 만료됐거나 이미 사용됐어요.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "참여하고 시작하기" })).not.toBeInTheDocument();
  });

  it("offers to resume when the link belongs to the session in this browser", async () => {
    fetchMock.mockImplementation(async (request: Request) =>
      new URL(request.url).pathname === "/api/v1/light/me/session"
        ? jsonResponse(joinedSession)
        : jsonResponse({ meCompleted: false }),
    );
    const user = userEvent.setup();
    renderInvite(undefined, "/invite/inv-a");

    await user.click(await screen.findByRole("button", { name: "이어서 하기" }));

    expect(await screen.findByRole("heading", { name: "라이트 질문" })).toBeInTheDocument();
    expect(invitationRequestCount()).toBe(0);
    expect(sessionStorage.getItem("activeSessionId")).toBe("session-a");
  });

  it("offers a retry instead of calling the link unavailable when the lookup fails", async () => {
    let isDown = true;
    respondToInvitation(() =>
      isDown ? jsonResponse({ code: "INTERNAL_ERROR", title: "오류" }, 503) : jsonResponse(invitation),
    );
    const user = userEvent.setup();
    renderInvite();

    const retry = await screen.findByRole("button", { name: "다시 시도" });
    expect(screen.queryByText("사용할 수 없는 초대 링크예요")).not.toBeInTheDocument();

    isDown = false;
    await user.click(retry);

    expect(await screen.findByText("파트너가 함께 해보자고 초대했어요")).toBeInTheDocument();
  });

  it("still finds the joined session after its check failed once", async () => {
    let isDown = true;
    fetchMock.mockImplementation(async (request: Request) => {
      if (new URL(request.url).pathname === "/api/v1/light/me/session") {
        return isDown ? jsonResponse({ code: "INTERNAL_ERROR", title: "오류" }, 503) : jsonResponse(joinedSession);
      }
      return jsonResponse({ code: "INVITATION_UNAVAILABLE", title: "없음" }, 404);
    });
    const user = userEvent.setup();
    renderInvite();

    const retry = await screen.findByRole("button", { name: "다시 시도" });
    expect(screen.queryByText("사용할 수 없는 초대 링크예요")).not.toBeInTheDocument();

    isDown = false;
    await user.click(retry);

    expect(await screen.findByRole("button", { name: "이어서 하기" })).toBeInTheDocument();
  });

  it("does not call a rate-limited link unavailable", async () => {
    respondToInvitation(() => jsonResponse({ code: "RATE_LIMITED", title: "많음" }, 429));

    renderInvite();

    expect(
      await screen.findByText("요청이 많아요. 잠시 후 다시 시도해 주세요."),
    ).toBeInTheDocument();
    expect(screen.queryByText("사용할 수 없는 초대 링크예요")).not.toBeInTheDocument();
  });

  it("does not look the invitation up again when the window regains focus", async () => {
    renderInvite();
    await screen.findByRole("button", { name: "참여하고 시작하기" });
    const before = fetchMock.mock.calls.length;

    await act(async () => {
      window.dispatchEvent(new Event("visibilitychange"));
      await new Promise((resolve) => setTimeout(resolve, 50));
    });

    expect(fetchMock.mock.calls.length).toBe(before);
  });

  it("does not look a loaded invitation up again when the connection returns", async () => {
    renderInvite();
    await screen.findByRole("button", { name: "참여하고 시작하기" });

    await reconnect();

    expect(invitationRequestCount()).toBe(1);
  });

  it("recovers by itself when the connection returns after a failed lookup", async () => {
    let isDown = true;
    respondToInvitation(() => {
      if (isDown) throw new TypeError("offline");
      return jsonResponse(invitation);
    });
    renderInvite();
    await screen.findByRole("button", { name: "다시 시도" });

    isDown = false;
    await reconnect();

    expect(await screen.findByRole("button", { name: "참여하고 시작하기" })).toBeInTheDocument();
  });

  it("tells when a rate-limited lookup can be tried again", async () => {
    respondToInvitation(() => jsonResponse({ code: "RATE_LIMITED" }, 429, { "Retry-After": "150" }));
    renderInvite();

    expect(await screen.findByText("요청이 많아요. 약 3분 뒤 다시 시도해 주세요.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "다시 시도" })).not.toBeInTheDocument();
  });

  it("keeps the retry button when the session check failed and the lookup is rate limited", async () => {
    let isDown = true;
    fetchMock.mockImplementation(async (request: Request) => {
      if (new URL(request.url).pathname === "/api/v1/light/me/session") {
        return isDown ? jsonResponse({ code: "INTERNAL_ERROR" }, 503) : jsonResponse(joinedSession);
      }
      return jsonResponse({ code: "RATE_LIMITED" }, 429);
    });
    const user = userEvent.setup();
    renderInvite();
    const retry = await screen.findByRole("button", { name: "다시 시도" });

    isDown = false;
    await user.click(retry);

    expect(await screen.findByRole("button", { name: "이어서 하기" })).toBeInTheDocument();
  });

  it("stores the joined session id and starts the light flow", async () => {
    const user = userEvent.setup();
    renderInvite();

    await user.click(await screen.findByRole("button", { name: "참여하고 시작하기" }));

    expect(await screen.findByRole("heading", { name: "라이트 질문" })).toBeInTheDocument();
    expect(sessionStorage.getItem("activeSessionId")).toBe("session-a");
  });
});
