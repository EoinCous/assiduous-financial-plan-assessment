import { useState } from "react";
import { Check, FileSearch, Pencil, X } from "lucide-react";
import type {
  DocumentFact,
  FactReviewAction,
  FactReviewStatus,
} from "./documentApi";
import { displayFactValue, getSourceLocation } from "./documentUtils";

interface FactReviewPanelProps {
  facts: DocumentFact[];
  canReview: boolean;
  busyFactId: string | null;
  onReview(
    fact: DocumentFact,
    action: FactReviewAction,
    correctedValue?: unknown,
    reason?: string,
  ): Promise<void>;
  onOpenSource(fact: DocumentFact): void;
}

export default function FactReviewPanel({
  facts,
  canReview,
  busyFactId,
  onReview,
  onOpenSource,
}: FactReviewPanelProps) {
  return (
    <section className="panel fact-review-panel" aria-label="Extracted fact review">
      <div className="panel-heading">
        <div>
          <h2>Extracted facts</h2>
          <p>Review each candidate against its parser-linked source evidence.</p>
        </div>
        <span className="document-format-summary">
          {facts.filter((fact) => fact.reviewStatus === "PENDING_REVIEW").length} AWAITING REVIEW
        </span>
      </div>
      {!canReview && (
        <p className="document-help-text">
          Your role allows viewing facts but not reviewing them. The backend enforces this
          permission.
        </p>
      )}
      {facts.length === 0 ? (
        <p className="document-empty-note">No extracted facts are available for this version.</p>
      ) : (
        <div className="fact-review-list">
          {facts.map((fact) => (
            <FactReviewCard
              key={fact.id}
              fact={fact}
              canReview={canReview}
              busy={busyFactId === fact.id}
              onReview={onReview}
              onOpenSource={onOpenSource}
            />
          ))}
        </div>
      )}
    </section>
  );
}

interface FactReviewCardProps {
  fact: DocumentFact;
  canReview: boolean;
  busy: boolean;
  onReview: FactReviewPanelProps["onReview"];
  onOpenSource: (fact: DocumentFact) => void;
}

function FactReviewCard({
  fact,
  canReview,
  busy,
  onReview,
  onOpenSource,
}: FactReviewCardProps) {
  const [correctedValue, setCorrectedValue] = useState(valueToInput(fact.currentValue ?? fact.originalValue));
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const terminal = fact.reviewStatus === "REJECTED";
  const currentValue = fact.currentValue ?? fact.originalValue;

  async function submit(action: FactReviewAction) {
    setError(null);
    if ((action === "CORRECT" || action === "REJECT") && !reason.trim()) {
      setError("Add a reason for correcting or rejecting this fact.");
      return;
    }

    let value: unknown;
    if (action === "CORRECT") {
      if (fact.valueType === "NUMBER") {
        value = Number(correctedValue);
        if (!correctedValue.trim() || !Number.isFinite(value)) {
          setError("Enter a valid number for this correction.");
          return;
        }
      } else if (fact.valueType === "BOOLEAN") {
        value = correctedValue === "true";
      } else {
        value = correctedValue.trim();
        if (!value) {
          setError("Enter a value for this correction.");
          return;
        }
      }
    }

    try {
      await onReview(fact, action, value, reason.trim() || undefined);
      setReason("");
    } catch (reviewError) {
      setError(reviewError instanceof Error
        ? reviewError.message
        : "The review was not saved. Refresh and try again.");
    }
  }

  return (
    <article className="fact-review-card">
      <div className="fact-review-card-heading">
        <div>
          <span className="fact-name">{fact.factName}</span>
          <span className={`fact-status fact-status-${fact.reviewStatus.toLowerCase()}`}>
            {formatReviewStatus(fact.reviewStatus)}
          </span>
        </div>
        {fact.confidence !== null && (
          <span className="fact-confidence">
            Confidence {Math.round(fact.confidence * 100)}%
          </span>
        )}
      </div>

      <dl className="fact-values">
        <div>
          <dt>Original extracted value</dt>
          <dd>{displayFactValue(fact.originalValue)}</dd>
        </div>
        <div>
          <dt>Current value</dt>
          <dd>{fact.reviewStatus === "REJECTED" ? "Rejected" : displayFactValue(currentValue)}</dd>
        </div>
        <div>
          <dt>Currency / unit</dt>
          <dd>{[fact.currency, fact.unit, fact.scale].filter(Boolean).join(" · ") || "Not specified"}</dd>
        </div>
        <div>
          <dt>Financial period</dt>
          <dd>{formatPeriod(fact)}</dd>
        </div>
        <div>
          <dt>Category / fact type</dt>
          <dd>{formatLabel(fact.category)} · {formatLabel(fact.factType)}</dd>
        </div>
      </dl>

      {fact.entityScope && <p className="fact-entity-scope">Scope: {fact.entityScope}</p>}

      <div className="fact-evidence">
        <div>
          <strong>Evidence</strong>
          <span>{getSourceLocation(fact)}</span>
        </div>
        <p>{fact.evidenceQuote}</p>
        <button
          className="text-button fact-source-button"
          type="button"
          onClick={() => onOpenSource(fact)}
        >
          <FileSearch size={14} />
          Open source
        </button>
        {fact.additionalSourceEvidence.length > 0 && (
          <ul className="fact-additional-evidence" aria-label="Additional source evidence">
            {fact.additionalSourceEvidence.map((evidence) => (
              <li key={`${evidence.sourceAnchor.fragmentId}:${evidence.evidenceQuote}`}>
                {formatSourceLocation(evidence.sourceAnchor)}: {evidence.evidenceQuote}
              </li>
            ))}
          </ul>
        )}
      </div>

      {canReview && !terminal && (
        <div className="fact-review-controls">
          <label>
            {fact.valueType === "BOOLEAN" ? "Corrected value" : "Correction"}
            {fact.valueType === "BOOLEAN" ? (
              <select
                aria-label={`Corrected value for ${fact.factName}`}
                value={correctedValue}
                disabled={busy}
                onChange={(event) => setCorrectedValue(event.target.value)}
              >
                <option value="true">True</option>
                <option value="false">False</option>
              </select>
            ) : (
              <input
                aria-label={`Corrected value for ${fact.factName}`}
                type={fact.valueType === "NUMBER" ? "number" : "text"}
                step={fact.valueType === "NUMBER" ? "any" : undefined}
                value={correctedValue}
                disabled={busy}
                onChange={(event) => setCorrectedValue(event.target.value)}
              />
            )}
          </label>
          <label>
            Reason for correction or rejection
            <textarea
              aria-label={`Review reason for ${fact.factName}`}
              value={reason}
              maxLength={1000}
              disabled={busy}
              onChange={(event) => setReason(event.target.value)}
            />
          </label>
          {error && <p className="document-inline-error" role="alert">{error}</p>}
          <div className="fact-review-actions">
            <button
              className="secondary-button"
              type="button"
              disabled={busy || fact.reviewStatus === "ACCEPTED" || fact.reviewStatus === "CORRECTED"}
              onClick={() => void submit("ACCEPT")}
            >
              <Check size={14} /> Accept
            </button>
            <button
              className="secondary-button"
              type="button"
              disabled={busy}
              onClick={() => void submit("CORRECT")}
            >
              <Pencil size={14} /> Correct
            </button>
            <button
              className="secondary-button secondary-button-danger"
              type="button"
              disabled={busy}
              onClick={() => void submit("REJECT")}
            >
              <X size={14} /> Reject
            </button>
            {busy && <span className="fact-review-saving" role="status">Saving review…</span>}
          </div>
        </div>
      )}
      {error && !canReview && <p className="document-inline-error" role="alert">{error}</p>}
    </article>
  );
}

function valueToInput(value: unknown): string {
  if (value === null || value === undefined) {
    return "";
  }
  return typeof value === "string" || typeof value === "number" || typeof value === "boolean"
    ? String(value)
    : JSON.stringify(value);
}

function formatPeriod(fact: DocumentFact): string {
  if (fact.periodLabel) {
    return fact.periodLabel;
  }
  if (fact.periodStart && fact.periodEnd) {
    return `${fact.periodStart} – ${fact.periodEnd}`;
  }
  return fact.periodStart ?? fact.periodEnd ?? "Not specified";
}

function formatReviewStatus(status: FactReviewStatus): string {
  return status.replaceAll("_", " ").toLowerCase().replace(/(^|\s)\S/g, (letter) => letter.toUpperCase());
}

function formatLabel(value: string): string {
  return value.replaceAll("_", " ").toLowerCase().replace(/(^|\s)\S/g, (letter) => letter.toUpperCase());
}

function formatSourceLocation(anchor: DocumentFact["sourceAnchor"]): string {
  if (anchor.formatType.toUpperCase() === "PDF") {
    return anchor.pageNumber ? `Page ${anchor.pageNumber}` : "PDF";
  }
  if (anchor.formatType.toUpperCase() === "XLSX") {
    return [anchor.sheetName, anchor.cellReference].filter(Boolean).join(" · ");
  }
  if (anchor.formatType.toUpperCase() === "CSV") {
    return [anchor.rowNumber && `Row ${anchor.rowNumber}`, anchor.columnNumber && `Column ${anchor.columnNumber}`]
      .filter(Boolean)
      .join(" · ");
  }
  return anchor.paragraphReference ?? "Document source";
}
