import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { useLightFormStore } from "@/features/save-light-answer";

import { LightFormPage } from "./LightFormPage";

const { fetchMock } = vi.hoisted(() => ({ fetchMock: vi.fn() }));

vi.mock("@/shared/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/shared/api")>();

  return { ...actual, apiClient: actual.createApiClient({ fetch: fetchMock }) };
});

const question = (order: number) => ({
  category: "저축",
  id: `question-${order}`,
  options: [
    { label: "가", value: 0 },
    { label: "나", value: 1 },
  ],
  order,
  subText: "",
  target: "self",
  text: `질문 ${order}`,
  type: "single_choice",
});

interface Input {
  answers: (number | null)[];
  guesses: (number | null)[];
}

// 새 백엔드처럼 빈칸이 있는 제출도 받고, 제출한 뒤의 저장은 거절한다.
const server = {
  beforeSave: (() => Promise.resolve()) as (input: Input) => Promise<void>,
  input: { answers: [], guesses: [] } as Input,
  isSaveDown: false,
  loseNextSubmitResponse: false,
  requests: [] as string[],
  submitted: null as Input | null,
};

const jsonResponse = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { headers: { "content-type": "application/json" }, status });

async function respond(request: Request): Promise<Response> {
  const { pathname } = new URL(request.url);

  if (pathname.endsWith("/questions")) {
    return jsonResponse({ description: "", questions: [question(1), question(2)], title: "", version: "light-v1" });
  }

  if (pathname.endsWith("/status")) {
    return jsonResponse({ meCompleted: server.submitted !== null, partnerCompleted: false, partnerJoined: true });
  }

  if (pathname.endsWith("/me/submit")) {
    server.requests.push("submit");
    server.submitted ??= server.input;
    if (server.loseNextSubmitResponse) {
      server.loseNextSubmitResponse = false;
      throw new TypeError("response lost");
    }
    return jsonResponse({ completedAt: "2026-12-24T00:00:00Z" });
  }

  if (request.method === "PATCH") {
    const input = (await request.json()) as Input;
    server.requests.push("save");
    await server.beforeSave(input);
    if (server.isSaveDown) {
      return jsonResponse({ code: "INTERNAL_ERROR" }, 503);
    }
    if (server.submitted !== null) {
      return jsonResponse({ code: "INPUT_LOCKED" }, 409);
    }
    server.input = input;
  }

  return jsonResponse(server.input);
}

async function openLastQuestion() {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={["/light/2"]}>
        <Routes>
          <Route element={<LightFormPage />} path="/light/:step" />
          <Route element={<h1>상대방을 기다리는 중</h1>} path="/waiting/:sessionId" />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
  await screen.findByRole("heading", { name: "질문 2" });
}

const myAnswer = (name: string) =>
  within(screen.getByRole("group", { name: "내 답" })).getByRole("button", { name });
const submitButton = () => screen.getByRole("button", { name: /입력 완료하기/ });
const findWaitingPage = () => screen.findByRole("heading", { name: "상대방을 기다리는 중" });

beforeEach(() => {
  Object.assign(server, {
    beforeSave: async () => {},
    input: { answers: [0, null], guesses: [0, 0] },
    isSaveDown: false,
    loseNextSubmitResponse: false,
    requests: [],
    submitted: null,
  });
  fetchMock.mockReset().mockImplementation(respond);
  sessionStorage.setItem("activeSessionId", "session-a");
  useLightFormStore.setState(useLightFormStore.getInitialState(), true);
});

describe("LightFormPage submit", () => {
  it("submits an answer chosen just before the submit button", async () => {
    await openLastQuestion();

    await userEvent.click(myAnswer("나"));
    await userEvent.click(submitButton());

    await findWaitingPage();
    expect(server.submitted?.answers).toEqual([0, 1]);
    expect(server.requests).toEqual(["save", "submit"]);
  });

  it("sends an answer whose autosave failed", async () => {
    await openLastQuestion();
    server.isSaveDown = true;
    await userEvent.click(myAnswer("나"));
    await waitFor(() => expect(useLightFormStore.getState().saveStatus).toBe("error"));

    server.isSaveDown = false;
    await userEvent.click(submitButton());

    await findWaitingPage();
    expect(server.submitted?.answers).toEqual([0, 1]);
  });

  it("does not submit when the answers cannot be saved", async () => {
    await openLastQuestion();
    server.isSaveDown = true;
    await userEvent.click(myAnswer("나"));
    await userEvent.click(submitButton());

    expect(await screen.findByRole("alert")).toHaveTextContent("제출하지 못했어요.");
    expect(server.requests).not.toContain("submit");
    expect(myAnswer("나")).toHaveAttribute("aria-pressed", "true");
  });

  it("waits for a slow autosave so that it cannot overwrite the last answer", async () => {
    let releaseFirstSave = () => {};
    server.beforeSave = (input) =>
      input.answers[1] === 0 ? new Promise((resolve) => (releaseFirstSave = resolve)) : Promise.resolve();
    await openLastQuestion();
    await userEvent.click(myAnswer("가"));
    await waitFor(() => expect(server.requests).toEqual(["save"]));

    await userEvent.click(myAnswer("나"));
    await userEvent.click(submitButton());
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(server.requests).toEqual(["save"]);
    releaseFirstSave();

    await findWaitingPage();
    expect(server.submitted?.answers).toEqual([0, 1]);
  });

  it("moves on when the first submit worked but its response was lost", async () => {
    server.loseNextSubmitResponse = true;
    await openLastQuestion();
    await userEvent.click(myAnswer("나"));
    await userEvent.click(submitButton());
    await screen.findByRole("alert");

    await userEvent.click(submitButton());

    await findWaitingPage();
    expect(server.submitted?.answers).toEqual([0, 1]);
  });

  it("saves and submits once when the button is double-clicked", async () => {
    await openLastQuestion();
    await userEvent.click(myAnswer("나"));
    await userEvent.dblClick(submitButton());

    await findWaitingPage();
    expect(server.requests).toEqual(["save", "submit"]);
  });
});
