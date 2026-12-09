import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { RefreshCw, Search } from "lucide-react";
import { ApiError } from "../../services/api";
import { useOrganisations } from "../../organisations/OrganisationContext";
import DocumentPreview from "./DocumentPreview";
import DocumentUploadPanel from "./DocumentUploadPanel";
import FactReviewPanel from "./FactReviewPanel";
import {
  documentApi,
  type DocumentFact,
  type DocumentSummary,
  type DocumentVersion,
  type DocumentsApi,
  type FactReviewAction,
} from "./documentApi";
import {
  formatBytes,
  formatDocumentDate,
  formatDocumentStatus,
  getLatestVersion,
  isProcessingStatus,
} from "./documentUtils";

interface DocumentsPageProps {
  api?: DocumentsApi;
}

interface PreviewState {
  documentId: string;
  versionId: string;
  downloadUrl: string;
  fact: DocumentFact | null;
}

interface VersionTarget {
  documentId: string;
  displayName: string;
  workflowId: string | null;
}

export default function DocumentsPage({ api = documentApi }: DocumentsPageProps) {
  const { selectedOrganisation } = useOrganisations();
  const organisationId = selectedOrganisation?.id ?? null;
  const canAnalyse = selectedOrganisation?.role !== "VIEWER";
  const canDelete = selectedOrganisation?.role === "OWNER" || selectedOrganisation?.role === "ADMIN";
  const [workflowInput, setWorkflowInput] = useState("");
  const [activeWorkflowId, setActiveWorkflowId] = useState<string>();
  const [workflowIdError, setWorkflowIdError] = useState<string | null>(null);
  const [documents, setDocuments] = useState<DocumentSummary[]>([]);
  const [factsByVersion, setFactsByVersion] = useState<Record<string, DocumentFact[]>>({});
  const [isLoading, setIsLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedReviewKey, setSelectedReviewKey] = useState<string | null>(null);
  const [reviewBusyFactId, setReviewBusyFactId] = useState<string | null>(null);
  const [preview, setPreview] = useState<PreviewState | null>(null);
  const [previewLoadingKey, setPreviewLoadingKey] = useState<string | null>(null);
  const [previewError, setPreviewError] = useState<string | null>(null);
  const [versionTarget, setVersionTarget] = useState<VersionTarget | null>(null);
  const [deletingDocumentId, setDeletingDocumentId] = useState<string | null>(null);
  const requestId = useRef(0);
  const previewRequestId = useRef(0);
  const reviewInFlight = useRef(false);
  const deletionInFlight = useRef(false);

  const loadDocuments = useCallback(async (signal?: AbortSignal) => {
    if (!organisationId) {
      setDocuments([]);
      setFactsByVersion({});
      setIsLoading(false);
      return;
    }

    const currentRequestId = ++requestId.current;
    setIsRefreshing(true);
    setLoadError(null);
    try {
      const loadedDocuments = await api.listDocuments(
        organisationId,
        activeWorkflowId,
        signal,
      );
      const factVersions = loadedDocuments.flatMap((document) =>
        document.versions
          .filter((version) => document.lifecycleStatus === "ACTIVE" && (
            version.processingStatus === "REVIEW_REQUIRED"
            || version.processingStatus === "PARTIAL"
            || version.processingStatus === "COMPLETED"))
          .map((version) => ({ documentId: document.id, versionId: version.id })),
      );
      const factResults = await Promise.all(factVersions.map(async ({ documentId, versionId }) => ({
        key: versionKey(documentId, versionId),
        facts: await api.listFacts(organisationId, documentId, versionId, signal),
      })));

      if (currentRequestId !== requestId.current || signal?.aborted) {
        return;
      }
      setDocuments(loadedDocuments);
      setFactsByVersion(Object.fromEntries(factResults.map(({ key, facts }) => [key, facts])));
    } catch (error) {
      if (currentRequestId === requestId.current && !signal?.aborted) {
        setLoadError(getApiErrorMessage(error));
      }
    } finally {
      if (currentRequestId === requestId.current && !signal?.aborted) {
        setIsLoading(false);
        setIsRefreshing(false);
      }
    }
  }, [activeWorkflowId, api, organisationId]);

  useEffect(() => {
    const controller = new AbortController();
    void loadDocuments(controller.signal);
    return () => {
      requestId.current += 1;
      controller.abort();
    };
  }, [loadDocuments]);

  useEffect(() => {
    setWorkflowInput("");
    setActiveWorkflowId(undefined);
    setVersionTarget(null);
  }, [organisationId]);

  useEffect(() => {
    setSelectedReviewKey(null);
    setPreview(null);
    setPreviewError(null);
    previewRequestId.current += 1;
  }, [organisationId, activeWorkflowId]);

  const hasProcessingDocuments = useMemo(
    () => documents.some((document) =>
      document.lifecycleStatus === "DELETION_PENDING"
      || document.versions.some((version) => isProcessingStatus(version.processingStatus))),
    [documents],
  );

  useEffect(() => {
    if (!hasProcessingDocuments || !organisationId) {
      return;
    }
    const timer = window.setTimeout(() => {
      void loadDocuments();
    }, 4000);
    return () => window.clearTimeout(timer);
  }, [hasProcessingDocuments, loadDocuments, organisationId, documents]);

  useEffect(() => {
    if (!preview) {
      return;
    }
    const documentExists = documents.some((document) =>
      document.id === preview.documentId
      && document.versions.some((version) => version.id === preview.versionId));
    if (!documentExists) {
      setPreview(null);
    }
  }, [documents, preview]);

  const selectedReview = selectedReviewKey
    ? findDocumentVersion(documents, selectedReviewKey)
    : null;
  const reviewFacts = selectedReview
    ? factsByVersion[versionKey(selectedReview.document.id, selectedReview.version.id)] ?? []
    : [];
  const previewDocument = preview
    ? documents.find((document) => document.id === preview.documentId) ?? null
    : null;
  const previewVersion = previewDocument && preview
    ? previewDocument.versions.find((version) => version.id === preview.versionId) ?? null
    : null;

  function applyWorkflowFilter() {
    const workflowId = workflowInput.trim();
    if (workflowId && !isUuid(workflowId)) {
      setWorkflowIdError("Enter a valid workflow ID, or leave this blank to view all documents.");
      return;
    }
    setWorkflowIdError(null);
    setActiveWorkflowId(workflowId || undefined);
  }

  async function openPreview(
    document: DocumentSummary,
    version: DocumentVersion,
    fact: DocumentFact | null = null,
  ) {
    const key = versionKey(document.id, version.id);
    const currentPreviewRequest = ++previewRequestId.current;
    setPreview(null);
    setPreviewError(null);
    setPreviewLoadingKey(key);
    try {
      const signedUrl = await api.getDownloadUrl(
        document.organisationId,
        document.id,
        version.id,
      );
      const validatedUrl = validateSignedUrl(signedUrl);
      if (currentPreviewRequest === previewRequestId.current) {
        setPreview({
          documentId: document.id,
          versionId: version.id,
          downloadUrl: validatedUrl,
          fact,
        });
      }
    } catch (error) {
      if (currentPreviewRequest === previewRequestId.current) {
        setPreviewError(getApiErrorMessage(error));
      }
    } finally {
      if (currentPreviewRequest === previewRequestId.current) {
        setPreviewLoadingKey(null);
      }
    }
  }

  async function reviewFact(
    fact: DocumentFact,
    action: FactReviewAction,
    correctedValue?: unknown,
    reason?: string,
  ) {
    if (!selectedReview || reviewInFlight.current) {
      return;
    }
    reviewInFlight.current = true;
    setReviewBusyFactId(fact.id);
    try {
      await api.reviewFact(
        selectedReview.document.organisationId,
        selectedReview.document.id,
        selectedReview.version.id,
        fact.id,
        action,
        correctedValue,
        reason,
      );
      await loadDocuments();
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        await loadDocuments();
        throw new Error(
          "This fact changed since it was loaded. The latest server data has been refreshed.",
          { cause: error },
        );
      }
      const message = getApiErrorMessage(error);
      throw new Error(message, { cause: error });
    } finally {
      reviewInFlight.current = false;
      setReviewBusyFactId(null);
    }
  }

  async function reprocessVersion(document: DocumentSummary, version: DocumentVersion) {
    try {
      await api.reprocessVersion(document.organisationId, document.id, version.id);
      setLoadError(null);
      await loadDocuments();
    } catch (error) {
      setLoadError(getApiErrorMessage(error));
    }
  }

  async function requestDocumentDeletion(document: DocumentSummary) {
    if (!canDelete || deletionInFlight.current) {
      return;
    }
    const confirmed = window.confirm(
      `Permanently delete "${document.displayName}"? All uploaded versions, extracted facts, source evidence, and review history will also be deleted.`,
    );
    if (!confirmed) {
      return;
    }
    deletionInFlight.current = true;
    setDeletingDocumentId(document.id);
    setLoadError(null);
    closePreview();
    setSelectedReviewKey(null);
    try {
      await api.deleteDocument(document.id);
      await loadDocuments();
    } catch (error) {
      setLoadError(`Document deletion failed: ${getApiErrorMessage(error)}`);
    } finally {
      deletionInFlight.current = false;
      setDeletingDocumentId(null);
    }
  }

  function closePreview() {
    previewRequestId.current += 1;
    setPreview(null);
    setPreviewLoadingKey(null);
    setPreviewError(null);
  }

  return (
    <div className="documents-page">
      <div className="page-title-block">
        <div className="eyebrow"><span className="eyebrow-line" /> DOCUMENT INTAKE</div>
        <h1>Documents</h1>
        <p>Upload source files, follow processing and review facts against their original evidence.</p>
      </div>

      <div className="document-scope-bar">
        <div className="document-scope-copy">
          <strong>{selectedOrganisation?.name ?? "Selected organisation"}</strong>
          <span>Documents are retrieved using your authenticated organisation membership.</span>
        </div>
        <div className="document-workflow-filter">
          <label htmlFor="workflow-filter">Workflow ID (optional)</label>
          <div className="document-workflow-input-row">
            <input
              id="workflow-filter"
              value={workflowInput}
              placeholder="All workflows"
              aria-invalid={Boolean(workflowIdError)}
              onChange={(event) => {
                setWorkflowInput(event.target.value);
                setWorkflowIdError(null);
              }}
              onKeyDown={(event) => {
                if (event.key === "Enter") {
                  applyWorkflowFilter();
                }
              }}
            />
            <button className="secondary-button" type="button" onClick={applyWorkflowFilter}>
              <Search size={14} /> Apply
            </button>
          </div>
          <span>
            Enter a workflow UUID to filter and attach uploads; leave blank to view all organisation documents.
          </span>
        </div>
      </div>

      <DocumentUploadPanel
        organisationId={organisationId ?? ""}
        workflowId={versionTarget
          ? versionTarget.workflowId ?? undefined
          : activeWorkflowId}
        documentId={versionTarget?.documentId}
        targetDisplayName={versionTarget?.displayName}
        workflowIdError={workflowIdError}
        canUpload={Boolean(organisationId) && canAnalyse}
        api={api}
        onUploaded={() => loadDocuments()}
        onClearVersionTarget={() => setVersionTarget(null)}
      />

      <section className="panel document-list-panel" aria-labelledby="documents-list-heading">
        <div className="panel-heading">
          <div>
            <h2 id="documents-list-heading">Document library</h2>
            <p>Latest upload and processing information returned by the backend.</p>
          </div>
          <button
            className="secondary-button"
            type="button"
            disabled={isRefreshing || !organisationId}
            onClick={() => void loadDocuments()}
          >
            <RefreshCw size={14} className={isRefreshing ? "document-refreshing" : ""} />
            Refresh
          </button>
        </div>
        {loadError && <p className="document-message document-message-error" role="alert">{loadError}</p>}
        {isLoading ? (
          <p className="document-empty-note" role="status">Loading documents…</p>
        ) : documents.length === 0 ? (
          <p className="document-empty-note">No documents have been uploaded for this scope.</p>
        ) : (
          <div className="document-list">
            {documents.map((document) => (
              <DocumentListItem
                key={document.id}
                document={document}
                factsByVersion={factsByVersion}
                previewLoadingKey={previewLoadingKey}
                selectedReviewKey={selectedReviewKey}
                onPreview={(version) => {
                  setSelectedReviewKey(null);
                  void openPreview(document, version);
                }}
                onReview={(version) => {
                  closePreview();
                  setSelectedReviewKey(versionKey(document.id, version.id));
                }}
                onReprocess={(version) => void reprocessVersion(document, version)}
                canUpload={canAnalyse}
                canDelete={canDelete}
                deleting={deletingDocumentId === document.id}
                deletionBusy={deletingDocumentId !== null}
                onDelete={() => void requestDocumentDeletion(document)}
                onNewVersion={() => {
                  closePreview();
                  setSelectedReviewKey(null);
                  setVersionTarget({
                    documentId: document.id,
                    displayName: document.displayName,
                    workflowId: document.workflowId,
                  });
                }}
              />
            ))}
          </div>
        )}
      </section>

      {selectedReview && (
        <FactReviewPanel
          facts={reviewFacts}
          canReview={canAnalyse}
          busyFactId={reviewBusyFactId}
          onReview={reviewFact}
          onOpenSource={(fact) => void openPreview(selectedReview.document, selectedReview.version, fact)}
        />
      )}
      {previewError && <p className="document-message document-message-error" role="alert">{previewError}</p>}
      {preview && previewDocument && previewVersion && (
        <DocumentPreview
          displayName={previewDocument.displayName}
          version={previewVersion}
          downloadUrl={preview.downloadUrl}
          fact={preview.fact}
          onClose={closePreview}
        />
      )}
    </div>
  );
}

interface DocumentListItemProps {
  document: DocumentSummary;
  factsByVersion: Record<string, DocumentFact[]>;
  previewLoadingKey: string | null;
  selectedReviewKey: string | null;
  canUpload: boolean;
  canDelete: boolean;
  deleting: boolean;
  deletionBusy: boolean;
  onPreview(version: DocumentVersion): void;
  onReview(version: DocumentVersion): void;
  onReprocess(version: DocumentVersion): void;
  onDelete(): void;
  onNewVersion(): void;
}

function DocumentListItem({
  document,
  factsByVersion,
  previewLoadingKey,
  selectedReviewKey,
  canUpload,
  canDelete,
  deleting,
  deletionBusy,
  onPreview,
  onReview,
  onReprocess,
  onDelete,
  onNewVersion,
}: DocumentListItemProps) {
  const latest = getLatestVersion(document.versions);
  const versions = [...document.versions].sort((a, b) => b.versionNumber - a.versionNumber);
  const deletionPending = document.lifecycleStatus === "DELETION_PENDING";
  return (
    <article className="document-list-item">
      <div className="document-list-item-heading">
        <div>
          <h3>{document.displayName}</h3>
          <span>
            {document.workflowId ? `Workflow ${document.workflowId}` : "Organisation document"}
          </span>
        </div>
        {deletionPending ? (
          <span className="document-status-pill document-status-deletion_pending">
            Deletion pending
          </span>
        ) : latest && (
        <span className={`document-status-pill document-status-${latest.processingStatus.toLowerCase()}`}>
          Latest · {formatDocumentStatus(latest.processingStatus)}
        </span>
        )}
        {canDelete && !deletionPending && (
          <button
            className="text-button"
            type="button"
            aria-label={`Delete ${document.displayName}`}
            disabled={deletionBusy}
            onClick={onDelete}
          >
            {deleting ? "Deleting…" : "Delete"}
          </button>
        )}
      </div>
      {deletionPending && (
        <p className="document-inline-error" role="status">
          Storage cleanup is pending and will be retried.
          {document.deletionErrorCode ? ` Last error: ${document.deletionErrorCode}.` : ""}
        </p>
      )}
      {!latest ? (
        <p className="document-empty-note">No uploaded versions are available.</p>
      ) : (
        <div className="document-version-list">
          {versions.map((version) => {
            const facts = factsByVersion[versionKey(document.id, version.id)] ?? [];
            const pendingFacts = facts.filter((fact) => fact.reviewStatus === "PENDING_REVIEW").length;
            const key = versionKey(document.id, version.id);
            return (
              <div className="document-version-row" key={version.id}>
                <div className="document-version-main">
                  <strong>Version {version.versionNumber} · {version.originalFilename}</strong>
                  <span className={`document-status-pill document-status-${version.processingStatus.toLowerCase()}`}>
                    {formatDocumentStatus(version.processingStatus)}
                  </span>
                  <span>
                    {version.detectedMimeType ?? version.declaredMimeType} · {formatBytes(version.fileSizeBytes)}
                  </span>
                  <span>
                    Uploaded by {version.uploadedByUserId.slice(0, 8)} · {formatDocumentDate(version.createdAt)}
                  </span>
                  {version.failureReason && (
                    <span className="document-inline-error">{version.failureReason}</span>
                  )}
                  <ProcessingMetrics metrics={version.processingMetrics} />
                  {version.processingStatus === "OCR_REQUIRED" && (
                    <span className="document-inline-error">
                      This file needs OCR, which is not currently available.
                    </span>
                  )}
                  {version.processingStatus === "UNSUPPORTED" && (
                    <span className="document-inline-error">
                      This file format is not supported for extraction.
                    </span>
                  )}
                  {version.processingStatus === "DUPLICATE" && (
                    <span className="document-help-text">
                      Duplicate of version {version.duplicateOfVersionId ?? "already stored"}.
                    </span>
                  )}
                </div>
                <div className="document-version-actions">
                  <span className="document-fact-count" aria-label={`${pendingFacts} facts awaiting review`}>
                    {pendingFacts} awaiting review
                  </span>
                  <button
                    className="text-button"
                    type="button"
                    disabled={deletionPending || version.processingStatus === "UPLOAD_PENDING" || previewLoadingKey === key}
                    onClick={() => onPreview(version)}
                  >
                    {previewLoadingKey === key ? "Opening…" : "Preview"}
                  </button>
                  <button
                    className="text-button"
                    type="button"
                    disabled={deletionPending}
                    aria-expanded={selectedReviewKey === key}
                    onClick={() => onReview(version)}
                  >
                    Review facts
                  </button>
                  {!deletionPending && canUpload && latest?.id === version.id && (
                    <button className="text-button" type="button" onClick={onNewVersion}>
                      Add version
                    </button>
                  )}
                  {!deletionPending && canUpload && ["REVIEW_REQUIRED", "PARTIAL", "COMPLETED", "FAILED", "OCR_REQUIRED"].includes(version.processingStatus) && (
                    <button className="text-button" type="button" onClick={() => onReprocess(version)}>
                      Reprocess
                    </button>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}
    </article>
  );
}

function ProcessingMetrics({
  metrics,
}: {
  metrics: DocumentVersion["processingMetrics"];
}) {
  const failures = Object.entries(parseRejectionReasons(metrics.rejectionReasonsJson));
  return (
    <details className="document-processing-metrics">
      <summary>Processing details</summary>
      <span>
        Pages {metrics.parsedPages}/{metrics.totalPages} parsed · {metrics.pagesWithoutText} without text ·
        {" "}{metrics.pagesProcessedWithOcr} OCR · Chunks {metrics.processedChunks}/{metrics.totalChunks}
        {" "}(failed {metrics.failedChunks}) · Facts {metrics.factsAccepted} accepted,
        {" "}{metrics.factsRejected} rejected
      </span>
      {failures.length > 0 && (
        <ul aria-label="Fact rejection reasons">
          {failures.map(([reason, count]) => <li key={reason}>{reason}: {count}</li>)}
        </ul>
      )}
    </details>
  );
}

function parseRejectionReasons(value: string): Record<string, number> {
  try {
    const parsed: unknown = JSON.parse(value);
    if (typeof parsed === "object" && parsed !== null && !Array.isArray(parsed)) {
      return Object.fromEntries(
        Object.entries(parsed).filter((entry): entry is [string, number] =>
          typeof entry[1] === "number" && Number.isInteger(entry[1]) && entry[1] > 0),
      );
    }
  } catch {
    return {};
  }
  return {};
}

function versionKey(documentId: string, versionId: string): string {
  return `${documentId}/${versionId}`;
}

function findDocumentVersion(
  documents: DocumentSummary[],
  key: string,
): { document: DocumentSummary; version: DocumentVersion } | null {
  for (const document of documents) {
    const version = document.versions.find((candidate) => versionKey(document.id, candidate.id) === key);
    if (version) {
      return { document, version };
    }
  }
  return null;
}

function isUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value);
}

function validateSignedUrl(signedUrl: string): string {
  const url = new URL(signedUrl);
  if (url.protocol !== "https:" && url.protocol !== "http:") {
    throw new Error("The document preview URL is invalid.");
  }
  return url.toString();
}

function getApiErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 401) {
      return "Your sign-in session is no longer valid. Sign in again to continue.";
    }
    if (error.status === 403) {
      return "You do not have permission to access this organisation document.";
    }
    if (error.status === 409) {
      return error.message || "The document changed. Refresh and try again.";
    }
  }
  return error instanceof Error ? error.message : "The request could not be completed.";
}
