import {
  DOCUMENT_FORMATS,
  type DocumentFact,
  type DocumentVersion,
  type DocumentExtension,
  type DocumentProcessingStatus,
} from "./documentApi";

export function getDocumentExtension(filename: string): DocumentExtension | null {
  const extension = filename.split(".").pop()?.toLowerCase();
  return extension && Object.hasOwn(DOCUMENT_FORMATS, extension)
    ? (extension as DocumentExtension)
    : null;
}

export function validateDocumentFile(
  file: File,
  maxFileSizeBytes: number,
): string | null {
  if (file.size === 0) {
    return "This file is empty.";
  }
  if (file.size > maxFileSizeBytes) {
    return `This file is larger than the ${formatBytes(maxFileSizeBytes)} limit.`;
  }
  const extension = getDocumentExtension(file.name);
  if (!extension) {
    return "Choose a PDF, XLSX, CSV or DOCX file.";
  }
  const browserType = file.type.split(";", 1)[0].trim().toLowerCase();
  const reportedExtension = (Object.keys(DOCUMENT_FORMATS) as DocumentExtension[]).find(
    (candidate) => DOCUMENT_FORMATS[candidate].mimeType === browserType,
  );
  if (reportedExtension && reportedExtension !== extension) {
    return "The filename extension and browser-reported file type do not match.";
  }
  return null;
}

export function getDocumentMimeType(filename: string): string | null {
  const extension = getDocumentExtension(filename);
  return extension ? DOCUMENT_FORMATS[extension].mimeType : null;
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) {
    return `${bytes} ${bytes === 1 ? "byte" : "bytes"}`;
  }
  if (bytes < 1024 * 1024) {
    return `${(bytes / 1024).toFixed(1)} KiB`;
  }
  const mebibytes = bytes / (1024 * 1024);
  return `${Number.isInteger(mebibytes) ? mebibytes : mebibytes.toFixed(1)} MiB`;
}

export function formatDocumentDate(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? "Date unavailable"
    : new Intl.DateTimeFormat(undefined, { dateStyle: "medium" }).format(date);
}

export function formatDocumentStatus(status: DocumentProcessingStatus): string {
  const labels: Record<DocumentProcessingStatus, string> = {
    UPLOAD_PENDING: "Upload pending",
    UPLOADED: "Uploaded",
    QUEUED: "Queued for processing",
    PROCESSING: "Processing",
    REVIEW_REQUIRED: "Review required",
    PARTIAL: "Partially processed",
    COMPLETED: "Completed",
    DUPLICATE: "Duplicate",
    FAILED: "Failed",
    UNSUPPORTED: "Unsupported",
    OCR_REQUIRED: "OCR required",
  };
  return labels[status];
}

export function isProcessingStatus(status: DocumentProcessingStatus): boolean {
  return ["UPLOAD_PENDING", "UPLOADED", "QUEUED", "PROCESSING"].includes(status);
}

export function getSourceLocation(fact: DocumentFact): string {
  const anchor = fact.sourceAnchor;
  switch (anchor.formatType.toUpperCase()) {
    case "PDF":
      return anchor.pageNumber ? `Page ${anchor.pageNumber}` : "PDF source location unavailable";
    case "XLSX": {
      const location = anchor.cellReference || "cell reference unavailable";
      return anchor.sheetName ? `${anchor.sheetName} · ${location}` : location;
    }
    case "CSV":
      return [
        anchor.rowNumber ? `Row ${anchor.rowNumber}` : null,
        anchor.columnNumber ? `Column ${anchor.columnNumber}` : null,
      ]
        .filter(Boolean)
        .join(" · ") || "CSV source location unavailable";
    case "DOCX":
      return anchor.paragraphReference || "Paragraph reference unavailable";
    default:
      return "Source location unavailable";
  }
}

export function getLatestVersion(versions: DocumentVersion[]): DocumentVersion | null {
  return versions.reduce<DocumentVersion | null>(
    (latest, version) =>
      !latest || version.versionNumber > latest.versionNumber ? version : latest,
    null,
  );
}

export function displayFactValue(value: unknown): string {
  if (value === null || value === undefined) {
    return "Not set";
  }
  if (typeof value === "string" || typeof value === "number" || typeof value === "boolean") {
    return String(value);
  }
  return JSON.stringify(value);
}
