const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080").replace(
  /\/+$/,
  "",
);

interface ApiResponse<T> {
  success: boolean;
  data: T | null;
  error: { code: string; message: string } | null;
}

export interface HealthStatus {
  status: string;
}

export async function fetchHealth(): Promise<HealthStatus> {
  const response = await fetch(`${apiBaseUrl}/api/v1/health`);
  const body: ApiResponse<HealthStatus> = await response.json();

  if (!response.ok || !body.success || !body.data) {
    throw new Error(body.error?.message ?? "The API health check failed.");
  }

  return body.data;
}
