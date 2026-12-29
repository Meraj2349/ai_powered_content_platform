import { http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it } from "vitest";
import { server } from "../test/server";
import { authAPI, storage, userAPI } from "./api";

const unauthorized = () => new HttpResponse(null, { status: 401 });

/** Accepts only the "fresh" token. */
const userInfo = http.get("*/api/v1/user/info", ({ request }) =>
  request.headers.get("Authorization") === "Bearer fresh"
    ? HttpResponse.json({ userInfo: { id: "u1" } })
    : unauthorized()
);

describe("expired sessions", () => {
  beforeEach(() => storage.setSession("expired", "refresh"));

  it("refreshes once for several requests and repeats them", async () => {
    let refreshes = 0;
    server.use(
      userInfo,
      http.get("*/api/v1/auth/refresh", ({ request }) => {
        refreshes++;
        expect(new URL(request.url).searchParams.get("refreshToken")).toBe("refresh");
        return HttpResponse.json({ jwt: "fresh" });
      })
    );
    const responses = await Promise.all([userAPI.getInfo(), userAPI.getInfo()]);
    expect(responses.map((r) => r.data.userInfo.id)).toEqual(["u1", "u1"]);
    expect(refreshes).toBe(1);
    expect(storage.token).toBe("fresh");
  });

  it("signs out when the refresh token is rejected", async () => {
    server.use(userInfo, http.get("*/api/v1/auth/refresh", unauthorized));
    await expect(userAPI.getInfo()).rejects.toThrow();
    expect(storage.token).toBeNull();
  });

  it("stays signed in when the server is only unavailable", async () => {
    server.use(
      userInfo,
      http.get("*/api/v1/auth/refresh", () => new HttpResponse(null, { status: 503 }))
    );
    await expect(userAPI.getInfo()).rejects.toThrow();
    expect(storage.token).toBe("expired");
  });

  it("does not treat a wrong password as an expired session", async () => {
    server.use(http.post("*/api/v1/auth/login", unauthorized));
    await expect(authAPI.login({ email: "a@b.c", password: "x" })).rejects.toThrow();
    expect(storage.token).toBe("expired");
  });
});
