import { supabaseClient } from "../../services/supabase";
import { apiClient, type ApiClient } from "../../services/api";

export interface DocumentUploadRequest {
  documentId?: string;
  workflowId?: string;
  displayName: string;
  originalFilename: string;
  declaredMimeType: string;
  fileSizeBytes: number;
}

export interface DocumentUploadCapability {
  documentId: string;
  versionId: string;
  versionNumber: number;
  objectPath: string;
  uploadToken: string;
  expiresAt: string;
  processingStatus: string;
}

export interface DocumentCompletion {
  documentId: string;
  versionId: string;
  processingStatus: string;
  detectedMimeType: string | null;
  fileSizeBytes: number;
  sha256: string | null;
  duplicateOfVersionId: string | null;
  failureReason: string | null;
}

export interface SignedUploadClient {
  storage: {
    from(bucket: string): {
      uploadToSignedUrl(
        path: string,
        token: string,
        file: File,
        options: { contentType: string; upsert: false },
      ): Promise<{ data: unknown; error: unknown }>;
    };
  };
}

export async function uploadDocument(
  organisationId: string,
  request: DocumentUploadRequest,
  file: File,
  idempotencyKey: string,
  client: ApiClient = apiClient,
  storage: SignedUploadClient | null = supabaseClient,
): Promise<DocumentCompletion> {
  if (!storage) {
    throw new Error("Supabase authentication and Storage client configuration is required.");
  }
  const base = `/api/v1/organisations/${encodeURIComponent(organisationId)}/documents`;
  const capability = await client.post<DocumentUploadRequest, DocumentUploadCapability>(
    `${base}/upload-requests`,
    request,
    { headers: { "Idempotency-Key": idempotencyKey } },
  );
  const { error } = await storage.storage
    .from("company-documents")
    .uploadToSignedUrl(capability.objectPath, capability.uploadToken, file, {
      contentType: file.type || request.declaredMimeType,
      upsert: false,
    });
  if (error) {
    throw error;
  }
  return client.post<Record<string, never>, DocumentCompletion>(
    `${base}/${encodeURIComponent(capability.documentId)}/versions/${encodeURIComponent(capability.versionId)}/complete`,
    {},
  );
}

export function listDocuments<TDocument>(
  organisationId: string,
  workflowId?: string,
): Promise<TDocument[]> {
  const query = workflowId ? `?workflowId=${encodeURIComponent(workflowId)}` : "";
  return apiClient.get<TDocument[]>(
    `/api/v1/organisations/${encodeURIComponent(organisationId)}/documents${query}`,
  );
}
