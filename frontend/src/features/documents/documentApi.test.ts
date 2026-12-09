import { describe, expect, it, vi } from "vitest";
import { ApiClient } from "../../services/api";
import {
  createDocumentsApi,
  getUploadErrorMessage,
  uploadDocument,
  type DocumentUploadCapability,
} from "./documentApi";

const request = {
  displayName: "Trial balance",
  originalFilename: "trial.csv",
  declaredMimeType: "text/csv",
  fileSizeBytes: 4,
};

function capability(): DocumentUploadCapability {
  return {
    documentId: "document-id",
    versionId: "version-id",
    versionNumber: 1,
    objectPath: "organisations/org/documents/document/versions/version/generated",
    uploadToken: "temporary-capability",
    expiresAt: "2026-12-08T16:00:00Z",
    processingStatus: "UPLOAD_PENDING",
  };
}

function completion() {
  return {
    documentId: "document-id",
    versionId: "version-id",
    processingStatus: "QUEUED" as const,
    detectedMimeType: "text/csv",
    fileSizeBytes: 4,
    sha256: "hash",
    duplicateOfVersionId: null,
    failureReason: null,
    lastErrorCode: null,
    processingMetrics: {
      totalPages: 0,
      parsedPages: 0,
      pagesWithoutText: 0,
      pagesProcessedWithOcr: 0,
      totalChunks: 0,
      processedChunks: 0,
      failedChunks: 0,
      factsGenerated: 0,
      factsAccepted: 0,
      factsRejected: 0,
      rejectionReasonsJson: "{}",
    },
  };
}

describe("document API", () => {
  it("uses the authenticated backend reservation, Supabase signed upload and backend confirmation", async () => {
    const calls: Array<{ path: string; init?: RequestInit }> = [];
    const fetcher: typeof fetch = async (input, init) => {
      const path = String(input);
      calls.push({ path, init });
      const data = path.endsWith("/upload-requests") ? capability() : completion();
      return new Response(JSON.stringify({ success: true, data, error: null }), {
        status: path.endsWith("/upload-requests") ? 201 : 200,
        headers: { "Content-Type": "application/json" },
      });
    };
    const api = new ApiClient("https://api.example.test", async () => "jwt", fetcher);
    const uploadToSignedUrl = vi.fn(async () => ({ data: {}, error: null }));
    const storage = {
      storage: {
        from: vi.fn(() => ({ uploadToSignedUrl })),
      },
    };
    const stages: string[] = [];

    const result = await uploadDocument(
      "org-id",
      request,
      new File(["a,b"], "trial.csv", { type: "text/csv" }),
      "upload-request-123",
      (stage) => stages.push(stage),
      api,
      storage,
    );

    expect(new Headers(calls[0].init?.headers).get("Authorization")).toBe("Bearer jwt");
    expect(new Headers(calls[0].init?.headers).get("Idempotency-Key")).toBe("upload-request-123");
    expect(calls[0].path).toContain("/api/v1/organisations/org-id/documents/upload-requests");
    expect(uploadToSignedUrl).toHaveBeenCalledWith(
      capability().objectPath,
      capability().uploadToken,
      expect.any(File),
      { contentType: "text/csv", upsert: false },
    );
    expect(calls[1].path).toContain("/documents/document-id/versions/version-id/complete");
    expect(stages).toEqual(["authorizing", "uploading", "confirming"]);
    expect(result.processingStatus).toBe("QUEUED");
  });

  it("verifies completion when an upload response is lost, enabling a safe same-key retry", async () => {
    const fetcher: typeof fetch = async (input) => {
      const path = String(input);
      const data = path.endsWith("/upload-requests") ? capability() : completion();
      return new Response(JSON.stringify({ success: true, data, error: null }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    };
    const api = new ApiClient("https://api.example.test", async () => "jwt", fetcher);
    const storage = {
      storage: {
        from: () => ({ uploadToSignedUrl: async () => ({ data: null, error: new Error("network lost") }) }),
      },
    };

    await expect(uploadDocument(
      "org-id",
      request,
      new File(["a,b"], "trial.csv", { type: "text/csv" }),
      "upload-request-456",
      undefined,
      api,
      storage,
    )).resolves.toMatchObject({ processingStatus: "QUEUED" });
  });

  it("does not claim success when both storage upload and server confirmation fail", async () => {
    const fetcher: typeof fetch = async (input) => {
      const path = String(input);
      if (path.endsWith("/upload-requests")) {
        return new Response(JSON.stringify({
          success: true,
          data: capability(),
          error: null,
        }), { status: 201, headers: { "Content-Type": "application/json" } });
      }
      return new Response(JSON.stringify({
        type: "about:blank",
        title: "Storage unavailable",
        status: 503,
        detail: "The uploaded object was not found in Storage.",
        code: "STORAGE_NOT_READY",
      }), { status: 503, headers: { "Content-Type": "application/problem+json" } });
    };
    const api = new ApiClient("https://api.example.test", async () => "jwt", fetcher);
    const storage = {
      storage: {
        from: () => ({ uploadToSignedUrl: async () => ({ data: null, error: new Error("upload failed") }) }),
      },
    };

    const error = await uploadDocument(
      "org-id",
      request,
      new File(["a,b"], "trial.csv"),
      "upload-request-789",
      undefined,
      api,
      storage,
    ).catch((uploadError: unknown) => uploadError);
    expect(getUploadErrorMessage(error)).toBe("The uploaded object was not found in Storage.");
  });

  it("fails safely when the authenticated Supabase client is unavailable", async () => {
    await expect(uploadDocument(
      "org-id",
      request,
      new File(["a,b"], "trial.csv"),
      "upload-request-987",
      undefined,
      undefined,
      null,
    )).rejects.toThrow("Supabase authentication and Storage client configuration is required.");
  });

  it("uses the existing organisation-scoped contracts for listing, source facts, download and review", async () => {
    const calls: Array<{ path: string; init?: RequestInit }> = [];
    const fetcher: typeof fetch = async (input, init) => {
      calls.push({ path: String(input), init });
      const isDownload = String(input).endsWith("/download");
      const isReprocess = String(input).endsWith("/reprocess");
      const isDelete = init?.method === "DELETE";
      const data = isDownload
        ? { signedUrl: "https://storage.example.test/signed" }
        : isReprocess
          ? completion()
          : isDelete
            ? { documentId: "document-id", lifecycleStatus: "DELETION_PENDING", errorCode: null }
          : [];
      return new Response(JSON.stringify({ success: true, data, error: null }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    };
    const apiClient = new ApiClient("https://api.example.test", async () => "jwt", fetcher);
    const api = createDocumentsApi(apiClient, null);

    await api.listDocuments("org-id", "workflow-id");
    await api.listFacts("org-id", "document-id", "version-id");
    await api.getDownloadUrl("org-id", "document-id", "version-id");
    await api.reprocessVersion("org-id", "document-id", "version-id");
    await api.deleteDocument("document-id");
    await api.reviewFact("org-id", "document-id", "version-id", "fact-id", "CORRECT", 42, "Checked");

    expect(calls.map(({ path }) => path)).toEqual([
      "https://api.example.test/api/v1/organisations/org-id/documents?workflowId=workflow-id",
      "https://api.example.test/api/v1/organisations/org-id/documents/document-id/versions/version-id/facts",
      "https://api.example.test/api/v1/organisations/org-id/documents/document-id/versions/version-id/download",
      "https://api.example.test/api/v1/organisations/org-id/documents/document-id/versions/version-id/reprocess",
      "https://api.example.test/api/v1/documents/document-id",
      "https://api.example.test/api/v1/organisations/org-id/documents/document-id/versions/version-id/facts/fact-id/review",
    ]);
    expect(calls[4].init?.method).toBe("DELETE");
    expect(JSON.parse(String(calls[5].init?.body))).toEqual({
      action: "CORRECT",
      correctedValue: 42,
      reason: "Checked",
    });
  });

  it("preserves backend 401 and 403 errors for the UI to handle", async () => {
    const apiClient = new ApiClient(
      "https://api.example.test",
      async () => "jwt",
      async () => new Response(JSON.stringify({
        type: "about:blank",
        title: "Forbidden",
        status: 403,
        detail: "Role cannot review this fact.",
        code: "ACCESS_DENIED",
      }), { status: 403, headers: { "Content-Type": "application/problem+json" } }),
    );
    const api = createDocumentsApi(apiClient, null);

    await expect(api.listDocuments("org-id")).rejects.toMatchObject({
      status: 403,
      code: "ACCESS_DENIED",
    });
  });

  it("clears the authenticated session after an unauthenticated API request", async () => {
    let unauthorizedCount = 0;
    const apiClient = new ApiClient(
      "https://api.example.test",
      async () => null,
      async () => new Response(null, { status: 401 }),
      async () => {
        unauthorizedCount++;
      },
    );
    const api = createDocumentsApi(apiClient, null);

    await expect(api.listDocuments("org-id")).rejects.toMatchObject({
      status: 401,
      code: "UNAUTHENTICATED",
    });
    expect(unauthorizedCount).toBe(1);
  });
});
