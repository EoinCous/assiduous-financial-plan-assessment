import { supabaseClient } from "../../services/supabase";
import { apiClient, type ApiClient } from "../../services/api";

export const MAX_DOCUMENT_FILE_SIZE_BYTES = getConfiguredMaximumFileSize();

export const DOCUMENT_FORMATS = {
  pdf: {
    mimeType: "application/pdf",
    label: "PDF",
  },
  xlsx: {
    mimeType: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    label: "Excel workbook",
  },
  csv: {
    mimeType: "text/csv",
    label: "CSV",
  },
  docx: {
    mimeType: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    label: "Word document",
  },
} as const;

export type DocumentExtension = keyof typeof DOCUMENT_FORMATS;
export type DocumentProcessingStatus =
  | "UPLOAD_PENDING"
  | "UPLOADED"
  | "QUEUED"
  | "PROCESSING"
  | "REVIEW_REQUIRED"
  | "PARTIAL"
  | "COMPLETED"
  | "DUPLICATE"
  | "FAILED"
  | "UNSUPPORTED"
  | "OCR_REQUIRED";

export type DocumentLifecycleStatus = "ACTIVE" | "DELETION_PENDING" | "DELETED";
export type FactReviewStatus = "PENDING_REVIEW" | "ACCEPTED" | "CORRECTED" | "REJECTED";
export type FactReviewAction = "ACCEPT" | "CORRECT" | "REJECT";
export type UploadStage = "authorizing" | "uploading" | "confirming";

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
  processingStatus: DocumentProcessingStatus;
}

export interface DocumentCompletion {
  documentId: string;
  versionId: string;
  processingStatus: DocumentProcessingStatus;
  detectedMimeType: string | null;
  fileSizeBytes: number;
  sha256: string | null;
  duplicateOfVersionId: string | null;
  failureReason: string | null;
  lastErrorCode: string | null;
}

export interface DocumentVersion {
  id: string;
  versionNumber: number;
  originalFilename: string;
  declaredMimeType: string;
  detectedMimeType: string | null;
  fileSizeBytes: number;
  sha256: string | null;
  duplicateOfVersionId: string | null;
  uploadedByUserId: string;
  processingStatus: DocumentProcessingStatus;
  failureReason: string | null;
  processingMetrics: DocumentProcessingMetrics;
  createdAt: string;
  updatedAt: string;
}

export interface DocumentProcessingMetrics {
  totalPages: number;
  parsedPages: number;
  pagesWithoutText: number;
  pagesProcessedWithOcr: number;
  totalChunks: number;
  processedChunks: number;
  failedChunks: number;
  factsGenerated: number;
  factsAccepted: number;
  factsRejected: number;
  rejectionReasonsJson: string;
}

export interface DocumentSummary {
  id: string;
  organisationId: string;
  workflowId: string | null;
  displayName: string;
  createdByUserId: string;
  createdAt: string;
  updatedAt: string;
  lifecycleStatus: DocumentLifecycleStatus;
  deletionErrorCode: string | null;
  versions: DocumentVersion[];
}

export interface DocumentDeletionResponse {
  documentId: string;
  lifecycleStatus: "DELETION_PENDING" | "DELETED";
  errorCode: string | null;
}

export interface SourceAnchor {
  fragmentId: string;
  formatType: string;
  anchorType: string;
  pageNumber: number | null;
  sheetName: string | null;
  cellReference: string | null;
  rowNumber: number | null;
  columnNumber: number | null;
  paragraphReference: string | null;
  contentType: string;
  supportingText: string;
}

export interface DocumentFact {
  id: string;
  factName: string;
  valueType: "NUMBER" | "STRING" | "BOOLEAN";
  originalValue: unknown;
  currentValue: unknown;
  currency: string | null;
  unit: string | null;
  scale: string | null;
  periodStart: string | null;
  periodEnd: string | null;
  periodLabel: string | null;
  entityScope: string | null;
  category: string;
  factType: "REPORTED" | "CALCULATED" | "MANAGEMENT_STATED";
  extractionStatus: string;
  evidenceQuote: string;
  confidence: number | null;
  extractionMethod: string;
  pipelineVersion: string;
  reviewStatus: FactReviewStatus;
  reviewedByUserId: string | null;
  reviewedAt: string | null;
  createdAt: string;
  sourceAnchor: SourceAnchor;
  additionalSourceEvidence: Array<{
    sourceAnchor: SourceAnchor;
    evidenceQuote: string;
  }>;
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

export interface DocumentsApi {
  readonly maxFileSizeBytes: number;
  listDocuments(
    organisationId: string,
    workflowId?: string,
    signal?: AbortSignal,
  ): Promise<DocumentSummary[]>;
  listFacts(
    organisationId: string,
    documentId: string,
    versionId: string,
    signal?: AbortSignal,
  ): Promise<DocumentFact[]>;
  uploadDocument(
    organisationId: string,
    request: DocumentUploadRequest,
    file: File,
    idempotencyKey: string,
    onStage?: (stage: UploadStage) => void,
  ): Promise<DocumentCompletion>;
  getDownloadUrl(
    organisationId: string,
    documentId: string,
    versionId: string,
    signal?: AbortSignal,
  ): Promise<string>;
  reprocessVersion(
    organisationId: string,
    documentId: string,
    versionId: string,
  ): Promise<DocumentCompletion>;
  deleteDocument(documentId: string): Promise<DocumentDeletionResponse>;
  reviewFact(
    organisationId: string,
    documentId: string,
    versionId: string,
    factId: string,
    action: FactReviewAction,
    correctedValue?: unknown,
    reason?: string,
  ): Promise<DocumentFact>;
}

class UploadVerificationError extends Error {
  readonly storageError: unknown;
  readonly verificationError: unknown;

  constructor(
    storageError: unknown,
    verificationError: unknown,
  ) {
    super("The upload could not be verified. Retry this upload to safely resume it.");
    this.name = "UploadVerificationError";
    this.storageError = storageError;
    this.verificationError = verificationError;
  }
}

export async function uploadDocument(
  organisationId: string,
  request: DocumentUploadRequest,
  file: File,
  idempotencyKey: string,
  onStage?: (stage: UploadStage) => void,
  client: ApiClient = apiClient,
  storage: SignedUploadClient | null = supabaseClient,
): Promise<DocumentCompletion> {
  if (!storage) {
    throw new Error("Supabase authentication and Storage client configuration is required.");
  }

  const base = documentBasePath(organisationId);
  onStage?.("authorizing");
  const capability = await client.post<DocumentUploadRequest, DocumentUploadCapability>(
    `${base}/upload-requests`,
    request,
    { headers: { "Idempotency-Key": idempotencyKey } },
  );

  onStage?.("uploading");
  const storageError = await uploadToStorage(
    storage,
    capability.objectPath,
    capability.uploadToken,
    file,
    request.declaredMimeType,
  );

  onStage?.("confirming");
  try {
    return await client.post<Record<string, never>, DocumentCompletion>(
      `${base}/${encodeURIComponent(capability.documentId)}/versions/${encodeURIComponent(capability.versionId)}/complete`,
      {},
    );
  } catch (verificationError) {
    if (storageError) {
      throw new UploadVerificationError(storageError, verificationError);
    }
    throw verificationError;
  }
}

export function createDocumentsApi(
  client: ApiClient = apiClient,
  storage: SignedUploadClient | null = supabaseClient,
): DocumentsApi {
  return {
    maxFileSizeBytes: MAX_DOCUMENT_FILE_SIZE_BYTES,

    listDocuments(organisationId, workflowId, signal) {
      const query = workflowId ? `?workflowId=${encodeURIComponent(workflowId)}` : "";
      return client.get<DocumentSummary[]>(
        `${documentBasePath(organisationId)}${query}`,
        { signal },
      );
    },

    listFacts(organisationId, documentId, versionId, signal) {
      return client.get<DocumentFact[]>(
        `${documentBasePath(organisationId)}/${encodeURIComponent(documentId)}/versions/${encodeURIComponent(versionId)}/facts`,
        { signal },
      );
    },

    uploadDocument(organisationId, request, file, idempotencyKey, onStage) {
      return uploadDocument(
        organisationId,
        request,
        file,
        idempotencyKey,
        onStage,
        client,
        storage,
      );
    },

    async getDownloadUrl(organisationId, documentId, versionId, signal) {
      const response = await client.get<{ signedUrl: string }>(
        `${documentBasePath(organisationId)}/${encodeURIComponent(documentId)}/versions/${encodeURIComponent(versionId)}/download`,
        { signal },
      );
      return response.signedUrl;
    },

    reprocessVersion(organisationId, documentId, versionId) {
      return client.post<Record<string, never>, DocumentCompletion>(
        `${documentBasePath(organisationId)}/${encodeURIComponent(documentId)}/versions/${encodeURIComponent(versionId)}/reprocess`,
        {},
      );
    },

    deleteDocument(documentId) {
      return client.delete<DocumentDeletionResponse>(
        `/api/v1/documents/${encodeURIComponent(documentId)}`,
      );
    },

    reviewFact(organisationId, documentId, versionId, factId, action, correctedValue, reason) {
      const request = {
        action,
        ...(correctedValue === undefined ? {} : { correctedValue }),
        ...(reason?.trim() ? { reason: reason.trim() } : {}),
      };
      return client.post<typeof request, DocumentFact>(
        `${documentBasePath(organisationId)}/${encodeURIComponent(documentId)}/versions/${encodeURIComponent(versionId)}/facts/${encodeURIComponent(factId)}/review`,
        request,
      );
    },
  };
}

export const documentApi = createDocumentsApi();

export function getUploadErrorMessage(error: unknown): string {
  if (error instanceof UploadVerificationError) {
    if (error.verificationError instanceof Error) {
      return error.verificationError.message;
    }
    return error.message;
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "The document could not be uploaded.";
}

function documentBasePath(organisationId: string): string {
  return `/api/v1/organisations/${encodeURIComponent(organisationId)}/documents`;
}

async function uploadToStorage(
  storage: SignedUploadClient,
  objectPath: string,
  uploadToken: string,
  file: File,
  contentType: string,
): Promise<unknown> {
  try {
    const result = await storage.storage
      .from("company-documents")
      .uploadToSignedUrl(objectPath, uploadToken, file, {
        contentType,
        upsert: false,
      });
    return result.error;
  } catch (error) {
    return error;
  }
}

function getConfiguredMaximumFileSize(): number {
  const configured = Number(import.meta.env.VITE_DOCUMENT_MAX_FILE_SIZE_BYTES);
  return Number.isSafeInteger(configured) && configured > 0
    ? configured
    : 20 * 1024 * 1024;
}
