import { describe, expect, it, vi } from "vitest";
import { ApiClient } from "../../services/api";
import { uploadDocument } from "./documentApi";

describe("uploadDocument", () => {
  it("uses the Supabase signed-upload SDK without upsert and confirms the same version", async () => {
    const calls: string[] = [];
    const fetcher: typeof fetch = async (input, init) => {
      const path = String(input);
      calls.push(path);
      if (path.endsWith("/upload-requests")) {
        expect(new Headers(init?.headers).get("Idempotency-Key")).toBe("upload-request-123");
        return new Response(JSON.stringify({
          success: true,
          data: {
            documentId: "document-id",
            versionId: "version-id",
            versionNumber: 1,
            objectPath: "organisations/org/documents/document/versions/version/generated",
            uploadToken: "temporary-capability",
            expiresAt: "2026-12-08T16:00:00Z",
            processingStatus: "PENDING_UPLOAD",
          },
          error: null,
        }), { status: 201, headers: { "Content-Type": "application/json" } });
      }
      return new Response(JSON.stringify({
        success: true,
        data: {
          documentId: "document-id",
          versionId: "version-id",
          processingStatus: "QUEUED",
          detectedMimeType: "text/csv",
          fileSizeBytes: 4,
          sha256: "hash",
        },
        error: null,
      }), { status: 200, headers: { "Content-Type": "application/json" } });
    };
    const api = new ApiClient("https://api.example.test", async () => "jwt", fetcher);
    const uploadToSignedUrl = vi.fn(async () => ({ data: {}, error: null }));
    const storage = {
      storage: {
        from: vi.fn(() => ({ uploadToSignedUrl })),
      },
    };

    const result = await uploadDocument(
      "org-id",
      {
        displayName: "Trial balance",
        originalFilename: "trial.csv",
        declaredMimeType: "text/csv",
        fileSizeBytes: 4,
      },
      new File(["a,b"], "trial.csv", { type: "text/csv" }),
      "upload-request-123",
      api,
      storage,
    );

    expect(uploadToSignedUrl).toHaveBeenCalledWith(
      "organisations/org/documents/document/versions/version/generated",
      "temporary-capability",
      expect.any(File),
      { contentType: "text/csv", upsert: false },
    );
    expect(calls[1]).toContain("/documents/document-id/versions/version-id/complete");
    expect(result.processingStatus).toBe("QUEUED");
  });

  it("does not confirm completion when direct signed upload fails", async () => {
    let requestCount = 0;
    const fetcher: typeof fetch = async () => {
      requestCount++;
      return new Response(JSON.stringify({
        success: true,
        data: {
          documentId: "document-id",
          versionId: "version-id",
          versionNumber: 1,
          objectPath: "object-path",
          uploadToken: "token",
          expiresAt: "2026-12-08T16:00:00Z",
          processingStatus: "PENDING_UPLOAD",
        },
        error: null,
      }), { status: 201, headers: { "Content-Type": "application/json" } });
    };
    const api = new ApiClient("https://api.example.test", async () => "jwt", fetcher);
    const storage = {
      storage: {
        from: () => ({ uploadToSignedUrl: async () => ({ data: null, error: new Error("upload failed") }) }),
      },
    };

    await expect(uploadDocument(
      "org-id",
      {
        displayName: "Trial balance",
        originalFilename: "trial.csv",
        declaredMimeType: "text/csv",
        fileSizeBytes: 4,
      },
      new File(["a,b"], "trial.csv", { type: "text/csv" }),
      "upload-request-456",
      api,
      storage,
    )).rejects.toThrow("upload failed");
    expect(requestCount).toBe(1);
  });
});
