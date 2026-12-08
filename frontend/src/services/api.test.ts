import { describe, expect, it, vi } from "vitest";
import { ApiClient, ApiError } from "./api";

function jsonResponse(body: unknown, status = 200, headers?: HeadersInit): Response {
  const responseHeaders = new Headers(headers);
  responseHeaders.set("Content-Type", "application/json");
  return new Response(JSON.stringify(body), { status, headers: responseHeaders });
}

describe("ApiClient", () => {
  it("calls fetch with the global receiver", async () => {
    const fetcher: typeof fetch = function (this: unknown) {
      expect(this).toBe(globalThis);
      return Promise.resolve(
        jsonResponse({ success: true, data: null, error: null }),
      );
    };
    const client = new ApiClient("https://api.example.test", async () => null, fetcher);

    await client.get("/api/v1/health", { authenticated: false });
  });

  it("sends the latest bearer token and caller headers on authenticated requests", async () => {
    let requestInit: RequestInit | undefined;
    const fetcher: typeof fetch = async (_input, init) => {
      requestInit = init;
      return jsonResponse({
        success: true,
        data: { id: "org-1" },
        error: null,
      });
    };
    const client = new ApiClient(
      "https://api.example.test",
      async () => "fresh-access-token",
      fetcher,
    );

    await expect(
      client.get<{ id: string }>("/api/v1/me", {
        headers: { "X-Correlation-ID": "request-123" },
      }),
    ).resolves.toEqual({ id: "org-1" });

    const headers = new Headers(requestInit?.headers);
    expect(headers.get("Authorization")).toBe("Bearer fresh-access-token");
    expect(headers.get("X-Correlation-ID")).toBe("request-123");
  });

  it("parses Problem Details and retains the correlation ID", async () => {
    const fetcher: typeof fetch = async () =>
      jsonResponse(
        {
          type: "about:blank",
          title: "Access denied",
          status: 403,
          detail: "You cannot access this organisation.",
          code: "ORGANISATION_ACCESS_DENIED",
          correlationId: "body-correlation-id",
        },
        403,
        { "X-Correlation-ID": "header-correlation-id" },
      );
    const client = new ApiClient("https://api.example.test", async () => "token", fetcher);

    const request = client.get("/api/v1/organisations/org-2");
    await expect(request).rejects.toMatchObject({
      name: "ApiError",
      status: 403,
      code: "ORGANISATION_ACCESS_DENIED",
      message: "You cannot access this organisation.",
      correlationId: "header-correlation-id",
    });
  });

  it("clears the local session on an authenticated 401", async () => {
    const clearSession = vi.fn(async () => {});
    const fetcher: typeof fetch = async () =>
      jsonResponse({ title: "Unauthorized", status: 401 }, 401);
    const client = new ApiClient(
      "https://api.example.test",
      async () => "expired-token",
      fetcher,
      clearSession,
    );

    await expect(client.get("/api/v1/me")).rejects.toBeInstanceOf(ApiError);
    expect(clearSession).toHaveBeenCalledOnce();
  });
});
