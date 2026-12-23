import { expect, test } from "@playwright/test";

import {
  answerEveryQuestion,
  joinInvitation,
  startLightSession,
  submitLightForm,
} from "./support/light-flow";

test("two independent participants can complete the light flow and download a share card", async ({ browser }) => {
  test.setTimeout(60_000);

  const contextA = await browser.newContext();
  const contextB = await browser.newContext();
  const pageA = await contextA.newPage();
  const pageB = await contextB.newPage();

  try {
    await pageA.goto("/");
    await startLightSession(pageA);
    await answerEveryQuestion(pageA, 0, 0);

    const sessionResponse = await pageA.request.get("/api/v1/light/me/session");
    expect(sessionResponse.ok()).toBe(true);
    const session = (await sessionResponse.json()) as { id: string; invitationCode: string };
    const invitationUrl = new URL(`/invite/${session.invitationCode}`, pageA.url()).toString();

    await joinInvitation(pageB, invitationUrl);
    await submitLightForm(pageA);

    // 대기 중 결과 URL 방문이 waiting 응답을 캐시에 남긴다. goto가 부팅한 SPA 안에서
    // 클라이언트 리다이렉트로 /waiting에 닿으므로, 이후 reload 없이 진행해야 캐시가 남는다.
    await pageA.goto(`/result/light/${session.id}`);
    await expect(pageA.getByRole("heading", { name: "상대방을 기다리는 중" })).toBeVisible();

    await answerEveryQuestion(pageB, 1, 1);
    await submitLightForm(pageB);

    const resultLinkA = pageA.getByRole("link", { name: "결과 보기" });
    const resultLinkB = pageB.getByRole("link", { name: "결과 보기" });
    await expect(resultLinkA).toBeVisible({ timeout: 15_000 });
    await expect(resultLinkB).toBeVisible({ timeout: 15_000 });
    await Promise.all([resultLinkA.click(), resultLinkB.click()]);

    await expect(pageA.getByRole("heading", { name: "라이트 결과" })).toBeVisible();
    await expect(pageB.getByRole("heading", { name: "라이트 결과" })).toBeVisible();

    const scoreA = await pageA.getByText(/^\d+ \/ \d+$/).first().innerText();
    const scoreB = await pageB.getByText(/^\d+ \/ \d+$/).first().innerText();
    expect(scoreA).toBe(scoreB);

    await pageA.getByRole("link", { name: "결과 공유" }).click();
    await expect(pageA.getByRole("heading", { name: "결과 공유" })).toBeVisible();
    const download = pageA.waitForEvent("download");
    await pageA.getByRole("button", { name: "이미지 저장" }).click();
    await expect(download).resolves.toBeTruthy();
  } finally {
    await contextA.close();
    await contextB.close();
  }
});

test("the partner resumes from the same invitation link", async ({ browser }) => {
  test.setTimeout(60_000);

  const contextA = await browser.newContext();
  const contextB = await browser.newContext();
  const pageA = await contextA.newPage();

  try {
    await pageA.goto("/");
    await startLightSession(pageA);
    await answerEveryQuestion(pageA, 0, 0);
    const sessionResponse = await pageA.request.get("/api/v1/light/me/session");
    const session = (await sessionResponse.json()) as { invitationCode: string };
    const invitationUrl = new URL(`/invite/${session.invitationCode}`, pageA.url()).toString();
    await submitLightForm(pageA);

    const closedPage = await contextB.newPage();
    await joinInvitation(closedPage, invitationUrl);
    const saved = closedPage.waitForResponse(
      (response) => response.request().method() === "PATCH" && response.url().endsWith("/me/input"),
    );
    const firstAnswer = (page: typeof closedPage) =>
      page.getByRole("group", { name: "내 답", exact: true }).getByRole("button").nth(1);
    await firstAnswer(closedPage).click();
    expect((await saved).ok()).toBe(true);
    await closedPage.close();

    const pageB = await contextB.newPage();
    await pageB.goto(invitationUrl);
    await pageB.getByRole("button", { name: "이어서 하기" }).click();
    await expect(firstAnswer(pageB)).toHaveAttribute("aria-pressed", "true");
    // Pressing the saved answer again would clear it, so continue from another option.
    await answerEveryQuestion(pageB, 0, 1);
    await submitLightForm(pageB);

    for (const page of [pageA, pageB]) {
      await page.getByRole("link", { name: "결과 보기" }).click({ timeout: 15_000 });
      await expect(page.getByRole("heading", { name: "라이트 결과" })).toBeVisible();
    }
  } finally {
    await contextA.close();
    await contextB.close();
  }
});

test("a cookie from the previous backend does not block a new session", async ({ baseURL, context, page }) => {
  await context.addCookies([{ name: "mrs_participant", url: baseURL, value: "stale" }]);

  await page.goto("/");
  await startLightSession(page);

  const answer = page.getByRole("group", { name: "내 답", exact: true }).getByRole("button").first();
  const saved = page.waitForResponse(
    (response) => response.request().method() === "PATCH" && response.url().endsWith("/me/input"),
  );
  await answer.click();
  expect((await saved).ok()).toBe(true);

  await page.reload();
  await expect(answer).toHaveAttribute("aria-pressed", "true");
});

test("a skipped question still leads to a result", async ({ browser }) => {
  test.setTimeout(60_000);

  const contextA = await browser.newContext();
  const contextB = await browser.newContext();
  const pageA = await contextA.newPage();
  const pageB = await contextB.newPage();

  try {
    await pageA.goto("/");
    await startLightSession(pageA);
    await answerEveryQuestion(pageA, 0, 0, { skipFirst: true });

    const sessionResponse = await pageA.request.get("/api/v1/light/me/session");
    const session = (await sessionResponse.json()) as { invitationCode: string };
    await joinInvitation(pageB, new URL(`/invite/${session.invitationCode}`, pageA.url()).toString());
    await submitLightForm(pageA);
    await answerEveryQuestion(pageB, 1, 1);
    await submitLightForm(pageB);

    for (const page of [pageA, pageB]) {
      await page.getByRole("link", { name: "결과 보기" }).click({ timeout: 15_000 });
      await expect(page.getByRole("heading", { name: "라이트 결과" })).toBeVisible();
    }
  } finally {
    await contextA.close();
    await contextB.close();
  }
});
