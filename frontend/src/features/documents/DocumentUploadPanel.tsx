import { useRef, useState, type DragEvent, type KeyboardEvent } from "react";
import { FileText, Upload, X } from "lucide-react";
import type {
  DocumentCompletion,
  DocumentsApi,
  UploadStage,
} from "./documentApi";
import { getUploadErrorMessage } from "./documentApi";
import {
  DOCUMENT_FORMATS,
} from "./documentApi";
import {
  formatBytes,
  getDocumentExtension,
  getDocumentMimeType,
  validateDocumentFile,
} from "./documentUtils";

type UploadItemStatus = "READY" | "UPLOADING" | "FAILED" | "COMPLETED";

interface UploadItem {
  id: string;
  idempotencyKey: string;
  file: File;
  displayName: string;
  documentName: string;
  documentId?: string;
  workflowId?: string;
  status: UploadItemStatus;
  stage: UploadStage | null;
  validationError: string | null;
  error: string | null;
  attempted: boolean;
  completion: DocumentCompletion | null;
}

interface DocumentUploadPanelProps {
  organisationId: string;
  workflowId?: string;
  documentId?: string;
  targetDisplayName?: string;
  workflowIdError?: string | null;
  canUpload: boolean;
  api: DocumentsApi;
  onUploaded(): Promise<void>;
  onClearVersionTarget?(): void;
}

const ACCEPTED_FILES = [
  ".pdf",
  ".xlsx",
  ".csv",
  ".docx",
  ...Object.values(DOCUMENT_FORMATS).map(({ mimeType }) => mimeType),
].join(",");

export default function DocumentUploadPanel({
  organisationId,
  workflowId,
  documentId,
  targetDisplayName,
  workflowIdError,
  canUpload,
  api,
  onUploaded,
  onClearVersionTarget,
}: DocumentUploadPanelProps) {
  const [items, setItems] = useState<UploadItem[]>([]);
  const [isDragging, setIsDragging] = useState(false);
  const inFlight = useRef(new Set<string>());
  const fileInput = useRef<HTMLInputElement>(null);

  function addFiles(files: FileList | File[]) {
    const newItems = Array.from(files).map((file) => {
      const validationError = validateDocumentFile(file, api.maxFileSizeBytes);
      return {
        id: createId(),
        idempotencyKey: createId(),
        file,
        displayName: targetDisplayName ?? removeExtension(file.name),
        documentName: targetDisplayName ?? "",
        documentId,
        workflowId,
        status: validationError ? "FAILED" as const : "READY" as const,
        stage: null,
        validationError,
        error: null,
        attempted: false,
        completion: null,
      };
    });
    setItems((current) => [...current, ...newItems]);
  }

  async function upload(itemId: string) {
    if (inFlight.current.has(itemId)) {
      return;
    }
    const item = items.find((candidate) => candidate.id === itemId);
    if (!item || item.validationError || item.status === "COMPLETED" || !item.displayName.trim()) {
      return;
    }

    inFlight.current.add(itemId);
    setItems((current) => current.map((candidate) => candidate.id === itemId
      ? {
          ...candidate,
          status: "UPLOADING",
          stage: "authorizing",
          error: null,
          attempted: true,
        }
      : candidate));

    const extension = getDocumentExtension(item.file.name);
    const declaredMimeType = extension ? getDocumentMimeType(item.file.name) : null;
    if (!declaredMimeType) {
      setItems((current) => current.map((candidate) => candidate.id === itemId
        ? { ...candidate, status: "FAILED", stage: null, error: "This file format is not supported." }
        : candidate));
      inFlight.current.delete(itemId);
      return;
    }

    try {
      const completion = await api.uploadDocument(
        organisationId,
        {
          ...(item.documentId ? { documentId: item.documentId } : {}),
          ...(item.workflowId ? { workflowId: item.workflowId } : {}),
          displayName: item.displayName.trim(),
          originalFilename: item.file.name,
          declaredMimeType,
          fileSizeBytes: item.file.size,
        },
        item.file,
        item.idempotencyKey,
        (stage) => setUploadStage(itemId, stage),
      );
      setItems((current) => current.map((candidate) => candidate.id === itemId
        ? { ...candidate, status: "COMPLETED", stage: null, completion, error: null }
        : candidate));
      await onUploaded();
    } catch (error) {
      setItems((current) => current.map((candidate) => candidate.id === itemId
        ? { ...candidate, status: "FAILED", stage: null, error: getUploadErrorMessage(error) }
        : candidate));
    } finally {
      inFlight.current.delete(itemId);
    }
  }

  function setUploadStage(itemId: string, stage: UploadStage) {
    setItems((current) => current.map((candidate) => candidate.id === itemId
      ? { ...candidate, stage }
      : candidate));
  }

  function handleDrop(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    setIsDragging(false);
    if (!canUpload) {
      return;
    }
    addFiles(event.dataTransfer.files);
  }

  function handleDropzoneKeyDown(event: KeyboardEvent<HTMLDivElement>) {
    if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      fileInput.current?.click();
    }
  }

  return (
    <section className="panel document-upload-panel" aria-labelledby="upload-heading">
      <div className="panel-heading">
        <div>
          <h2 id="upload-heading">{documentId ? "Add document version" : "Add source documents"}</h2>
          <p>
            {documentId && targetDisplayName
              ? `Adding a new immutable version of ${targetDisplayName}.`
              : "Upload files for secure processing and source-linked review."}
          </p>
        </div>
        <div className="document-upload-panel-actions">
          {documentId && onClearVersionTarget && (
            <button className="text-button" type="button" onClick={onClearVersionTarget}>
              Upload a new document instead
            </button>
          )}
          <span className="document-format-summary">MAX {formatBytes(api.maxFileSizeBytes)}</span>
        </div>
      </div>

      <div
        className={`document-dropzone${isDragging ? " document-dropzone-active" : ""}${!canUpload ? " document-dropzone-disabled" : ""}`}
        role="button"
        tabIndex={canUpload ? 0 : -1}
        aria-label="Choose or drop documents"
        aria-disabled={!canUpload}
        onClick={(event) => {
          if (canUpload && event.target !== fileInput.current) {
            fileInput.current?.click();
          }
        }}
        onKeyDown={handleDropzoneKeyDown}
        onDragEnter={(event) => {
          event.preventDefault();
          setIsDragging(true);
        }}
        onDragOver={(event) => event.preventDefault()}
        onDragLeave={(event) => {
          if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
            setIsDragging(false);
          }
        }}
        onDrop={handleDrop}
      >
        <input
          ref={fileInput}
          aria-label="Select documents"
          className="document-file-input"
          type="file"
          multiple
          accept={ACCEPTED_FILES}
          disabled={!canUpload}
          onChange={(event) => {
            if (event.currentTarget.files) {
              addFiles(event.currentTarget.files);
            }
            event.currentTarget.value = "";
          }}
        />
        <span className="document-dropzone-icon"><Upload size={19} /></span>
        <span className="document-dropzone-title">Drop files here or browse</span>
        <span className="document-dropzone-description">
          PDF, XLSX, CSV or DOCX · up to {formatBytes(api.maxFileSizeBytes)} each
        </span>
      </div>

      {!canUpload && (
        <p className="document-help-text">
          Your organisation role does not allow document uploads. The backend remains the
          authority for all access.
        </p>
      )}
      {documentId && targetDisplayName && (
        <p className="document-help-text">
          This upload will be saved as another version of “{targetDisplayName}”; earlier versions remain unchanged.
        </p>
      )}
      {workflowIdError && <p className="document-message document-message-error" role="alert">{workflowIdError}</p>}
      {items.length > 0 && (
        <ul className="document-upload-queue" aria-label="Upload queue">
          {items.map((item) => {
            const extension = getDocumentExtension(item.file.name);
            const formatLabel = extension
              ? DOCUMENT_FORMATS[extension].label
              : "Unsupported file";
            const busy = item.status === "UPLOADING";
            const blockedByVersionUpload = Boolean(
              documentId
              && items.some((candidate) =>
                candidate.id !== item.id && candidate.status === "UPLOADING"),
            );
            return (
              <li className="document-upload-item" key={item.id}>
                <span className="document-upload-file-icon"><FileText size={17} /></span>
                <div className="document-upload-details">
                  <strong>{item.file.name}</strong>
                  <span>{formatLabel} · {formatBytes(item.file.size)}</span>
                  {item.documentId || item.attempted ? (
                    <span className="document-upload-display-name">
                      {item.documentId ? `New version of ${item.documentName}` : `Document name: ${item.displayName}`}
                    </span>
                  ) : !item.documentId && (
                    <label className="document-upload-name">
                      Document name
                      <input
                        aria-label={`Document name for ${item.file.name}`}
                        value={item.displayName}
                        disabled={!canUpload || item.attempted}
                        maxLength={255}
                        onChange={(event) => setItems((current) => current.map((candidate) =>
                          candidate.id === item.id
                            ? { ...candidate, displayName: event.target.value }
                            : candidate))}
                      />
                    </label>
                  )}
                  {item.validationError && <span className="document-inline-error" role="alert">{item.validationError}</span>}
                  {item.error && <span className="document-inline-error" role="alert">{item.error}</span>}
                  {busy && (
                    <div className="document-upload-progress">
                      <progress aria-label={`Upload progress: ${item.file.name}`} />
                      <span>{stageLabel(item.stage)}</span>
                    </div>
                  )}
                  {item.completion && (
                    <span className="document-inline-success">
                      Upload confirmed · {item.completion.processingStatus.replaceAll("_", " ")}
                    </span>
                  )}
                </div>
                <div className="document-upload-actions">
                  {item.status === "COMPLETED" ? (
                    <span className="document-status-pill document-status-completed">Uploaded</span>
                  ) : (
                    <button
                      className="secondary-button"
                      type="button"
                      disabled={!canUpload || busy || blockedByVersionUpload || Boolean(item.validationError) || !item.displayName.trim() || Boolean(workflowIdError)}
                      onClick={() => void upload(item.id)}
                    >
                      {busy ? "Uploading…" : item.attempted ? "Retry safely" : "Upload"}
                    </button>
                  )}
                  {!item.attempted && item.status !== "UPLOADING" && (
                    <button
                      className="icon-button document-remove-button"
                      type="button"
                      aria-label={`Remove ${item.file.name}`}
                      onClick={() => setItems((current) => current.filter((candidate) => candidate.id !== item.id))}
                    >
                      <X size={16} />
                    </button>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

function stageLabel(stage: UploadStage | null): string {
  switch (stage) {
    case "authorizing":
      return "Requesting an upload capability…";
    case "uploading":
      return "Uploading securely…";
    case "confirming":
      return "Verifying upload with the server…";
    default:
      return "Preparing upload…";
  }
}

function removeExtension(filename: string): string {
  return filename.replace(/\.[^.]+$/, "") || filename;
}

function createId(): string {
  return globalThis.crypto?.randomUUID?.()
    ?? `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`;
}
