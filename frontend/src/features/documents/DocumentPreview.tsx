import { Download, ExternalLink, X } from "lucide-react";
import type { DocumentFact, DocumentVersion } from "./documentApi";
import { formatBytes, getSourceLocation } from "./documentUtils";

interface DocumentPreviewProps {
  displayName: string;
  version: DocumentVersion;
  downloadUrl: string;
  fact: DocumentFact | null;
  onClose(): void;
}

export default function DocumentPreview({
  displayName,
  version,
  downloadUrl,
  fact,
  onClose,
}: DocumentPreviewProps) {
  const isPdf = version.detectedMimeType === "application/pdf"
    || version.declaredMimeType === "application/pdf";
  const pdfUrl = isPdf && fact?.sourceAnchor.pageNumber
    ? pageUrl(downloadUrl, fact.sourceAnchor.pageNumber)
    : downloadUrl;

  return (
    <section className="panel document-preview-panel" aria-label="Document preview">
      <div className="document-preview-heading">
        <div>
          <span className="eyebrow"><span className="eyebrow-line" /> DOCUMENT PREVIEW</span>
          <h2>{displayName} · version {version.versionNumber}</h2>
        </div>
        <button
          className="icon-button"
          type="button"
          aria-label="Close document preview"
          onClick={onClose}
        >
          <X size={18} />
        </button>
      </div>

      <div className="document-preview-meta">
        <span>{version.detectedMimeType ?? version.declaredMimeType}</span>
        <span>{formatBytes(version.fileSizeBytes)}</span>
        {fact && <span>{getSourceLocation(fact)}</span>}
      </div>

      {fact && (
        <aside className="document-source-evidence" aria-label="Validated source evidence">
          <strong>Validated source excerpt</strong>
          <p>{fact.sourceAnchor.supportingText}</p>
          {fact.evidenceQuote !== fact.sourceAnchor.supportingText && (
            <blockquote>{fact.evidenceQuote}</blockquote>
          )}
        </aside>
      )}

      {isPdf ? (
        <iframe
          className="document-pdf-frame"
          title={`Preview of ${displayName}`}
          src={pdfUrl}
          referrerPolicy="no-referrer"
        />
      ) : (
        <div className="document-preview-fallback">
          <p>
            This format does not have an in-browser preview. Use the secure,
            time-limited link to open or download the original file.
          </p>
          {fact && <p>The source excerpt above is linked to the exact parser anchor.</p>}
        </div>
      )}

      <a
        className="secondary-button document-download-link"
        href={downloadUrl}
        target="_blank"
        rel="noopener noreferrer"
        referrerPolicy="no-referrer"
      >
        <Download size={15} />
        Open or download original
        <ExternalLink size={14} />
      </a>
    </section>
  );
}

function pageUrl(signedUrl: string, pageNumber: number): string {
  const url = new URL(signedUrl);
  if (url.protocol !== "https:" && url.protocol !== "http:") {
    throw new Error("The document preview URL is invalid.");
  }
  url.hash = `page=${pageNumber}`;
  return url.toString();
}
