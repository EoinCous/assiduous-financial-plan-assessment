import { supabaseClient } from "./supabase";

const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080").replace(
  /\/+$/,
  "",
);

export interface ProblemDetails {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  code?: string;
  correlationId?: string;
}

interface ApiEnvelope<T> {
  success: boolean;
  data: T | null;
  error: { code: string; message: string } | null;
}

export class ApiError extends Error {
  readonly status: number | null;
  readonly code: string;
  readonly correlationId: string | null;
  readonly problem: ProblemDetails | null;
  cleanupError: unknown = null;
  sessionError: unknown = null;

  constructor(
    status: number | null,
    code: string,
    message: string,
    correlationId: string | null = null,
    problem: ProblemDetails | null = null,
  ) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.correlationId = correlationId;
    this.problem = problem;
  }
}

export interface ApiRequestOptions {
  authenticated?: boolean;
  signal?: AbortSignal;
  headers?: HeadersInit;
}

type Fetcher = typeof fetch;
type AccessTokenProvider = () => Promise<string | null>;
type UnauthorizedHandler = () => Promise<void>;

export class ApiClient {
  private readonly baseUrl: string;
  private readonly getAccessToken: AccessTokenProvider;
  private readonly fetcher: Fetcher;
  private readonly onUnauthorized: UnauthorizedHandler;

  constructor(
    baseUrl: string,
    getAccessToken: AccessTokenProvider,
    fetcher: Fetcher = globalThis.fetch,
    onUnauthorized: UnauthorizedHandler = async () => {},
  ) {
    this.baseUrl = baseUrl.replace(/\/+$/, "");
    this.getAccessToken = getAccessToken;
    this.fetcher = fetcher.bind(globalThis);
    this.onUnauthorized = onUnauthorized;
  }

  get<TResponse>(path: string, options: ApiRequestOptions = {}): Promise<TResponse> {
    return this.request<TResponse>(
      path,
      { method: "GET", headers: options.headers, signal: options.signal },
      options,
    );
  }

  post<TRequest, TResponse>(
    path: string,
    body: TRequest,
    options: ApiRequestOptions = {},
  ): Promise<TResponse> {
    const headers = new Headers(options.headers);
    headers.set("Content-Type", "application/json");
    return this.request<TResponse>(
      path,
      {
        method: "POST",
        headers,
        body: JSON.stringify(body),
        signal: options.signal,
      },
      options,
    );
  }

  delete<TResponse>(path: string, options: ApiRequestOptions = {}): Promise<TResponse> {
    return this.request<TResponse>(
      path,
      { method: "DELETE", headers: options.headers, signal: options.signal },
      options,
    );
  }

  private async request<TResponse>(
    path: string,
    init: RequestInit,
    options: ApiRequestOptions,
  ): Promise<TResponse> {
    const authenticated = options.authenticated ?? true;
    const headers = new Headers(init.headers);
    headers.set("Accept", "application/json");

    if (authenticated) {
      let accessToken: string | null;
      try {
        accessToken = await this.getAccessToken();
      } catch (sessionError) {
        const error = new ApiError(
          401,
          "SESSION_UNAVAILABLE",
          "The current sign-in session could not be verified.",
        );
        error.sessionError = sessionError;
        await this.clearSession(error);
        throw error;
      }

      if (!accessToken) {
        const error = new ApiError(
          401,
          "UNAUTHENTICATED",
          "Sign in to continue.",
        );
        await this.clearSession(error);
        throw error;
      }
      headers.set("Authorization", `Bearer ${accessToken}`);
    }

    const response = await this.fetcher(`${this.baseUrl}${normalizePath(path)}`, {
      ...init,
      headers,
      credentials: "omit",
    });

    if (!response.ok) {
      const error = await this.createResponseError(response);
      if (response.status === 401 && authenticated) {
        await this.clearSession(error);
      }
      throw error;
    }

    const payload = await readJson(response);
    if (!isApiEnvelope(payload) || !payload.success) {
      const envelopeError = isApiEnvelope(payload) ? payload.error : null;
      throw new ApiError(
        response.status,
        envelopeError?.code ?? "INVALID_API_RESPONSE",
        envelopeError?.message ?? "The API returned an invalid response.",
        response.headers.get("X-Correlation-ID"),
      );
    }

    return payload.data as TResponse;
  }

  private async createResponseError(response: Response): Promise<ApiError> {
    const body = await readJson(response);
    const problem = isProblemDetails(body) ? body : null;
    const envelopeError = isApiEnvelope(body) ? body.error : null;
    const code =
      problem?.code ??
      envelopeError?.code ??
      (response.status === 401
        ? "UNAUTHENTICATED"
        : response.status === 403
          ? "ACCESS_DENIED"
          : "REQUEST_FAILED");
    const message =
      problem?.detail ??
      problem?.title ??
      envelopeError?.message ??
      `The request failed with status ${response.status}.`;
    const correlationId =
      response.headers.get("X-Correlation-ID") ??
      problem?.correlationId ??
      null;

    return new ApiError(response.status, code, message, correlationId, problem);
  }

  private async clearSession(error: ApiError): Promise<void> {
    try {
      await this.onUnauthorized();
    } catch (cleanupError) {
      error.cleanupError = cleanupError;
    }
  }
}

function normalizePath(path: string): string {
  return path.startsWith("/") ? path : `/${path}`;
}

async function readJson(response: Response): Promise<unknown> {
  try {
    return await response.json();
  } catch (error) {
    if (error instanceof SyntaxError) {
      return null;
    }
    throw error;
  }
}

function isApiEnvelope(value: unknown): value is ApiEnvelope<unknown> {
  return (
    typeof value === "object" &&
    value !== null &&
    "success" in value &&
    typeof value.success === "boolean" &&
    "data" in value
  );
}

function isProblemDetails(value: unknown): value is ProblemDetails {
  if (typeof value !== "object" || value === null) {
    return false;
  }
  const problem = value as Record<string, unknown>;
  const hasProblemField = [
    "type",
    "title",
    "status",
    "detail",
    "instance",
    "code",
    "correlationId",
  ].some((field) => field in problem);
  return (
    hasProblemField &&
    (problem.type === undefined || typeof problem.type === "string") &&
    (problem.title === undefined || typeof problem.title === "string") &&
    (problem.status === undefined || typeof problem.status === "number") &&
    (problem.detail === undefined || typeof problem.detail === "string") &&
    (problem.instance === undefined || typeof problem.instance === "string") &&
    (problem.code === undefined || typeof problem.code === "string") &&
    (problem.correlationId === undefined ||
      typeof problem.correlationId === "string")
  );
}

export interface HealthStatus {
  status: string;
}

export interface OrganisationSummary {
  id: string;
  name: string;
  createdAt: string;
  role: "OWNER" | "ADMIN" | "ANALYST" | "VIEWER";
}

const tokenProvider: AccessTokenProvider = async () => {
  if (!supabaseClient) {
    return null;
  }
  const { data, error } = await supabaseClient.auth.getSession();
  if (error) {
    throw error;
  }
  return data.session?.access_token ?? null;
};

const clearLocalSession: UnauthorizedHandler = async () => {
  if (!supabaseClient) {
    return;
  }
  const { error } = await supabaseClient.auth.signOut({ scope: "local" });
  if (error) {
    throw error;
  }
};

export const apiClient = new ApiClient(apiBaseUrl, tokenProvider, globalThis.fetch, clearLocalSession);

export function fetchHealth(): Promise<HealthStatus> {
  return apiClient.get<HealthStatus>("/api/v1/health", { authenticated: false });
}

export function fetchMyOrganisations(): Promise<OrganisationSummary[]> {
  return apiClient.get<OrganisationSummary[]>("/api/v1/me/organisations");
}

export function createOrganisation(name: string): Promise<OrganisationSummary> {
  return apiClient.post<{ name: string }, OrganisationSummary>(
    "/api/v1/organisations",
    { name },
  );
}
