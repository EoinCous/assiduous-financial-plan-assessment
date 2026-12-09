import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../../auth/AuthContext";
import { ApiError } from "../../services/api";
import type { OrganisationSummary } from "../../services/api";
import { createAuthGateway, createTestSession } from "../../test/authTestUtils";
import {
  OrganisationProvider,
  useOrganisations,
  type OrganisationApi,
} from "../../organisations/OrganisationContext";
import DocumentsPage from "./DocumentsPage";
import type {
  DocumentFact,
  DocumentSummary,
  DocumentVersion,
  DocumentsApi,
  SourceAnchor,
} from "./documentApi";

const firstOrganisation: OrganisationSummary = {
  id: "org-1",
  name: "Northstar Planning",
  createdAt: "2026-01-01T00:00:00.000Z",
  role: "OWNER",
};

const secondOrganisation: OrganisationSummary = {
  ...firstOrganisation,
  id: "org-2",
  name: "Harbour Group",
};

const defaultAnchor: SourceAnchor = {
  fragmentId: "fragment-1",
  formatType: "PDF",
  anchorType: "PDF_PAGE",
  pageNumber: 3,
  sheetName: null,
  cellReference: null,
  rowNumber: null,
  columnNumber: null,
  paragraphReference: null,
  contentType: "text/plain",
  supportingText: "Revenue for the year was EUR 100.",
};

function makeVersion(overrides: Partial<DocumentVersion> = {}): DocumentVersion {
  return {
    id: "version-1",
    versionNumber: 1,
    originalFilename: "annual-report.pdf",
    declaredMimeType: "application/pdf",
    detectedMimeType: "application/pdf",
    fileSizeBytes: 1200,
    sha256: "digest",
    duplicateOfVersionId: null,
    uploadedByUserId: "user-12345678",
    processingStatus: "REVIEW_REQUIRED",
    failureReason: null,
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
    createdAt: "2026-02-01T10:00:00.000Z",
    updatedAt: "2026-02-01T10:01:00.000Z",
    ...overrides,
  };
}

function makeDocument(
  version: DocumentVersion = makeVersion(),
  overrides: Partial<DocumentSummary> = {},
): DocumentSummary {
  return {
    id: "document-1",
    organisationId: "org-1",
    workflowId: null,
    displayName: "Annual report",
    createdByUserId: "user-12345678",
    createdAt: "2026-02-01T10:00:00.000Z",
    updatedAt: "2026-02-01T10:01:00.000Z",
    lifecycleStatus: "ACTIVE",
    deletionErrorCode: null,
    versions: [version],
    ...overrides,
  };
}

function makeFact(overrides: Partial<DocumentFact> = {}): DocumentFact {
  return {
    id: "fact-1",
    factName: "Revenue",
    valueType: "NUMBER",
    originalValue: 100,
    currentValue: null,
    currency: "EUR",
    unit: "currency",
    scale: "millions",
    periodStart: "2025-01-01",
    periodEnd: "2025-12-31",
    periodLabel: "FY2025",
    entityScope: "Group",
    category: "FINANCIAL_PERFORMANCE",
    factType: "REPORTED",
    extractionStatus: "VALIDATED",
    evidenceQuote: "Revenue for the year was EUR 100.",
    confidence: 0.91,
    extractionMethod: "MOCK",
    pipelineVersion: "v1",
    reviewStatus: "PENDING_REVIEW",
    reviewedByUserId: null,
    reviewedAt: null,
    createdAt: "2026-02-01T10:01:00.000Z",
    sourceAnchor: defaultAnchor,
    additionalSourceEvidence: [],
    ...overrides,
  };
}

function createApi(overrides: Partial<DocumentsApi> = {}): DocumentsApi {
  return {
    maxFileSizeBytes: 5,
    listDocuments: vi.fn(async () => []),
    listFacts: vi.fn(async () => []),
    uploadDocument: vi.fn(async () => ({
      documentId: "document-1",
      versionId: "version-1",
      processingStatus: "QUEUED" as const,
      detectedMimeType: "text/csv",
      fileSizeBytes: 4,
      sha256: "sha",
      duplicateOfVersionId: null,
      failureReason: null,
      lastErrorCode: null,
      processingMetrics: makeVersion().processingMetrics,
    })),
    getDownloadUrl: vi.fn(async () => "https://storage.example.test/signed-file"),
    reprocessVersion: vi.fn(async () => ({
      documentId: "document-1",
      versionId: "version-1",
      processingStatus: "QUEUED" as const,
      detectedMimeType: "application/pdf",
      fileSizeBytes: 1200,
      sha256: "digest",
      duplicateOfVersionId: null,
      failureReason: null,
      lastErrorCode: null,
      processingMetrics: makeVersion().processingMetrics,
    })),
    deleteDocument: vi.fn(async (documentId: string) => ({
      documentId,
      lifecycleStatus: "DELETION_PENDING" as const,
      errorCode: null,
    })),
    reviewFact: vi.fn(async () => makeFact()),
    ...overrides,
  };
}

function renderDocuments(
  api: DocumentsApi,
  {
    twoOrganisations = false,
    role = firstOrganisation.role,
  }: { twoOrganisations?: boolean; role?: OrganisationSummary["role"] } = {},
) {
  const auth = createAuthGateway(createTestSession());
  const organisations: OrganisationApi = {
    list: vi.fn(async () => twoOrganisations
      ? [{ ...firstOrganisation, role }, secondOrganisation]
      : [{ ...firstOrganisation, role }]),
    create: vi.fn(async () => firstOrganisation),
  };

  function PageHarness() {
    const context = useOrganisations();
    return (
      <>
        {twoOrganisations && (
          <button type="button" onClick={() => context.selectOrganisation(secondOrganisation.id)}>
            Switch organisation
          </button>
        )}
        <DocumentsPage api={api} />
      </>
    );
  }

  return render(
    <AuthProvider authClient={auth.gateway}>
      <OrganisationProvider api={organisations}>
        <PageHarness />
      </OrganisationProvider>
    </AuthProvider>,
  );
}

describe("DocumentsPage upload and listing", () => {
  it("accepts selected and dropped supported files and shows indeterminate upload progress", async () => {
    const user = userEvent.setup();
    const api = createApi();
    let finishUpload: (() => void) | undefined;
    api.uploadDocument = vi.fn(async (_org, _request, _file, _key, onStage) => {
      onStage?.("uploading");
      await new Promise<void>((resolve) => {
        finishUpload = resolve;
      });
      return {
        documentId: "document-1",
        versionId: "version-1",
        processingStatus: "QUEUED" as const,
        detectedMimeType: "text/csv",
        fileSizeBytes: 4,
        sha256: "sha",
        duplicateOfVersionId: null,
        failureReason: null,
        lastErrorCode: null,
      };
    });
    renderDocuments(api);
    const file = new File(["a,b"], "trial.csv", { type: "text/csv" });
    fireEvent.change(screen.getByLabelText("Select documents"), {
      target: { files: [file] },
    });
    expect(await screen.findByText("trial.csv")).toBeInTheDocument();

    await user.dblClick(screen.getByRole("button", { name: "Upload" }));
    expect(api.uploadDocument).toHaveBeenCalledOnce();
    expect(await screen.findByRole("progressbar", { name: "Upload progress: trial.csv" }))
      .toBeInTheDocument();
    expect(screen.getByText("Uploading securely…")).toBeInTheDocument();

    await act(async () => finishUpload?.());
    expect(await screen.findByText("Upload confirmed · QUEUED")).toBeInTheDocument();

    const dropped = new File(["b,c"], "dropped.csv", { type: "text/csv" });
    fireEvent.drop(screen.getByRole("button", { name: "Choose or drop documents" }), {
      dataTransfer: { files: [dropped] },
    });
    expect(await screen.findByText("dropped.csv")).toBeInTheDocument();
  });

  it("gives client-side feedback for unsupported, empty and oversized files", async () => {
    const api = createApi();
    renderDocuments(api);
    fireEvent.change(screen.getByLabelText("Select documents"), {
      target: { files: [
      new File(["x"], "notes.txt", { type: "text/plain" }),
      new File([""], "empty.csv", { type: "text/csv" }),
      new File(["123456"], "large.csv", { type: "text/csv" }),
      new File(["a,b"], "wrong.pdf", { type: "text/csv" }),
      ] },
    });

    expect(await screen.findByText("Choose a PDF, XLSX, CSV or DOCX file.")).toBeInTheDocument();
    expect(screen.getByText("This file is empty.")).toBeInTheDocument();
    expect(screen.getByText("This file is larger than the 5 bytes limit.")).toBeInTheDocument();
    expect(screen.getByText("The filename extension and browser-reported file type do not match."))
      .toBeInTheDocument();
    expect(api.uploadDocument).not.toHaveBeenCalled();
  });

  it("retries with the same idempotency key and confirms only backend completion", async () => {
    const user = userEvent.setup();
    const api = createApi({
      uploadDocument: vi.fn()
        .mockRejectedValueOnce(new ApiError(503, "STORAGE_NOT_READY", "Storage is unavailable."))
        .mockResolvedValue({
          documentId: "document-1",
          versionId: "version-1",
          processingStatus: "QUEUED",
          detectedMimeType: "text/csv",
          fileSizeBytes: 4,
          sha256: "sha",
          duplicateOfVersionId: null,
          failureReason: null,
          lastErrorCode: null,
        }),
    });
    renderDocuments(api);
    fireEvent.change(screen.getByLabelText("Select documents"), {
      target: { files: [new File(["a,b"], "trial.csv")] },
    });
    expect(await screen.findByText("trial.csv")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Upload" }));
    await waitFor(() => expect(api.uploadDocument).toHaveBeenCalledOnce());
    expect(await screen.findByText("Storage is unavailable.")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Retry safely" }));

    await waitFor(() => expect(api.uploadDocument).toHaveBeenCalledTimes(2));
    const firstCall = vi.mocked(api.uploadDocument).mock.calls[0];
    const secondCall = vi.mocked(api.uploadDocument).mock.calls[1];
    expect(firstCall[3]).toBe(secondCall[3]);
    expect(await screen.findByText("Upload confirmed · QUEUED")).toBeInTheDocument();
  });

  it("uploads a new immutable version against the selected logical document", async () => {
    const user = userEvent.setup();
    const api = createApi({
      maxFileSizeBytes: 100,
      listDocuments: vi.fn(async () => [
        makeDocument(makeVersion(), { workflowId: "workflow-1" }),
      ]),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");
    await user.click(screen.getByRole("button", { name: "Add version" }));
    expect(screen.getByRole("heading", { name: "Add document version" })).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Select documents"), {
      target: { files: [new File(["new version"], "annual-report.pdf")] },
    });
    await user.click(screen.getByRole("button", { name: "Upload" }));
    await waitFor(() => expect(api.uploadDocument).toHaveBeenCalledOnce());
    expect(vi.mocked(api.uploadDocument).mock.calls[0]?.[1]).toMatchObject({
      documentId: "document-1",
      workflowId: "workflow-1",
      displayName: "Annual report",
      originalFilename: "annual-report.pdf",
    });
  });

  it("uses the applied workflow scope for both listing and new uploads", async () => {
    const user = userEvent.setup();
    const api = createApi();
    renderDocuments(api);
    await screen.findByText("No documents have been uploaded for this scope.");
    const workflowId = "1d1b76c3-8ef1-4870-8d35-c6c2dd833850";
    await user.type(screen.getByLabelText("Workflow ID (optional)"), workflowId);
    await user.click(screen.getByRole("button", { name: /Apply/ }));
    await waitFor(() => {
      expect(api.listDocuments).toHaveBeenLastCalledWith("org-1", workflowId, expect.any(AbortSignal));
    });

    fireEvent.change(screen.getByLabelText("Select documents"), {
      target: { files: [new File(["a,b"], "trial.csv")] },
    });
    await user.click(screen.getByRole("button", { name: "Upload" }));
    await waitFor(() => expect(api.uploadDocument).toHaveBeenCalledOnce());
    expect(vi.mocked(api.uploadDocument).mock.calls[0]?.[1]).toMatchObject({ workflowId });
  });

  it("lists persisted backend status and updates it on refresh", async () => {
    const user = userEvent.setup();
    let status: DocumentVersion["processingStatus"] = "QUEUED";
    const api = createApi({
      listDocuments: vi.fn(async () => [makeDocument(makeVersion({ processingStatus: status }))]),
    });
    renderDocuments(api);
    expect(await screen.findByText("Queued for processing")).toBeInTheDocument();

    status = "COMPLETED";
    await user.click(screen.getByRole("button", { name: "Refresh" }));
    expect(await screen.findByText("Completed")).toBeInTheDocument();
  });

  it("confirms permanent deletion and shows the pending cleanup status", async () => {
    const user = userEvent.setup();
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(true);
    const api = createApi({
      listDocuments: vi.fn()
        .mockResolvedValueOnce([makeDocument()])
        .mockResolvedValue([makeDocument(makeVersion(), {
          lifecycleStatus: "DELETION_PENDING",
          deletionErrorCode: "STORAGE_DELETE_FAILED",
        })]),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");

    await user.click(screen.getByRole("button", { name: "Delete Annual report" }));

    expect(confirm).toHaveBeenCalledWith(expect.stringContaining(
      "All uploaded versions, extracted facts, source evidence, and review history will also be deleted.",
    ));
    await waitFor(() => expect(api.deleteDocument).toHaveBeenCalledWith("document-1"));
    expect(await screen.findByText("Deletion pending")).toBeInTheDocument();
    expect(screen.getByText(/STORAGE_DELETE_FAILED/)).toBeInTheDocument();
    confirm.mockRestore();
  });

  it("hides deletion controls from users without administrative permission", async () => {
    const api = createApi({ listDocuments: vi.fn(async () => [makeDocument()]) });
    renderDocuments(api, { role: "ANALYST" });

    await screen.findByText("Annual report");

    expect(screen.queryByRole("button", { name: "Delete Annual report" })).not.toBeInTheDocument();
    expect(api.deleteDocument).not.toHaveBeenCalled();
  });

  it("shows a useful error when document deletion fails", async () => {
    const user = userEvent.setup();
    vi.spyOn(window, "confirm").mockReturnValue(true);
    const api = createApi({
      listDocuments: vi.fn(async () => [makeDocument()]),
      deleteDocument: vi.fn().mockRejectedValue(new Error("The deletion service is unavailable.")),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");

    await user.click(screen.getByRole("button", { name: "Delete Annual report" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Document deletion failed: The deletion service is unavailable.",
    );
    vi.restoreAllMocks();
  });

  it("polls processing status and stops polling after a terminal state", async () => {
    vi.useFakeTimers();
    try {
      const api = createApi();
      vi.mocked(api.listDocuments)
        .mockResolvedValueOnce([makeDocument(makeVersion({ processingStatus: "PROCESSING" }))])
        .mockResolvedValueOnce([makeDocument(makeVersion({ processingStatus: "COMPLETED" }))]);
      const view = renderDocuments(api);
      await act(async () => {
        await Promise.resolve();
      });
      expect(screen.getByText("Processing")).toBeInTheDocument();

      await act(async () => {
        await vi.advanceTimersByTimeAsync(4000);
      });
      expect(screen.getByText("Completed")).toBeInTheDocument();
      const callCount = vi.mocked(api.listDocuments).mock.calls.length;
      view.unmount();
      await act(async () => {
        await vi.advanceTimersByTimeAsync(8000);
      });
      expect(api.listDocuments).toHaveBeenCalledTimes(callCount);
    } finally {
      vi.useRealTimers();
    }
  });

  it("cleans up a pending status poll when the page unmounts", async () => {
    vi.useFakeTimers();
    try {
      const api = createApi({
        listDocuments: vi.fn(async () => [
          makeDocument(makeVersion({ processingStatus: "PROCESSING" })),
        ]),
      });
      const view = renderDocuments(api);
      await act(async () => {
        await Promise.resolve();
      });
      expect(screen.getByText("Processing")).toBeInTheDocument();
      const callCount = vi.mocked(api.listDocuments).mock.calls.length;
      view.unmount();
      await act(async () => {
        await vi.advanceTimersByTimeAsync(8000);
      });
      expect(api.listDocuments).toHaveBeenCalledTimes(callCount);
    } finally {
      vi.useRealTimers();
    }
  });

  it("closes preview and reloads documents when the selected organisation changes", async () => {
    const user = userEvent.setup();
    const api = createApi({
      listDocuments: vi.fn(async (organisationId) => organisationId === "org-1"
        ? [makeDocument()]
        : []),
    });
    renderDocuments(api, { twoOrganisations: true });
    await screen.findByText("Annual report");
    await user.click(screen.getByRole("button", { name: "Preview" }));
    expect(await screen.findByRole("region", { name: "Document preview" })).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Switch organisation" }));
    await waitFor(() => expect(vi.mocked(api.listDocuments).mock.calls.at(-1)?.[0]).toBe("org-2"));
    expect(screen.queryByRole("region", { name: "Document preview" })).not.toBeInTheDocument();
  });
});

describe("document source navigation", () => {
  it.each([
    ["PDF", { ...defaultAnchor, formatType: "PDF", pageNumber: 7 }, "Page 7"],
    ["XLSX", { ...defaultAnchor, formatType: "XLSX", anchorType: "XLSX_CELL", pageNumber: null, sheetName: "Income", cellReference: "D12" }, "Income · D12"],
    ["CSV", { ...defaultAnchor, formatType: "CSV", anchorType: "CSV_ROW", pageNumber: null, rowNumber: 18, columnNumber: 4 }, "Row 18 · Column 4"],
    ["DOCX", { ...defaultAnchor, formatType: "DOCX", anchorType: "DOCX_PARAGRAPH", pageNumber: null, paragraphReference: "paragraph-12" }, "paragraph-12"],
  ] as const)("navigates to validated %s evidence without inventing coordinates", async (format, sourceAnchor, expectedLocation) => {
    const user = userEvent.setup();
    const version = makeVersion({
      originalFilename: `source.${format.toLowerCase()}`,
      declaredMimeType: format === "PDF" ? "application/pdf" : `application/${format.toLowerCase()}`,
      detectedMimeType: format === "PDF" ? "application/pdf" : `application/${format.toLowerCase()}`,
    });
    const api = createApi({
      listDocuments: vi.fn(async () => [makeDocument(version)]),
      listFacts: vi.fn(async () => [makeFact({ sourceAnchor })]),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");
    await user.click(screen.getByRole("button", { name: "Review facts" }));
    await user.click(screen.getByRole("button", { name: "Open source" }));

    const preview = await screen.findByRole("region", { name: "Document preview" });
    expect(within(preview).getByText(expectedLocation)).toBeInTheDocument();
    expect(within(preview).getByText(sourceAnchor.supportingText)).toBeInTheDocument();
    expect(api.getDownloadUrl).toHaveBeenCalledWith("org-1", "document-1", "version-1");
    if (format === "PDF") {
      expect(within(preview).getByTitle("Preview of Annual report")).toHaveAttribute(
        "src",
        "https://storage.example.test/signed-file#page=7",
      );
    } else {
      expect(within(preview).queryByTitle("Preview of Annual report")).not.toBeInTheDocument();
      expect(within(preview).getByText(/does not have an in-browser preview/)).toBeInTheDocument();
      expect(within(preview).getByRole("link", { name: /Open or download original/ }))
        .toHaveAttribute("href", "https://storage.example.test/signed-file");
    }
  });

  it("shows a safe error for an unauthorised preview request", async () => {
    const user = userEvent.setup();
    const api = createApi({
      listDocuments: vi.fn(async () => [makeDocument()]),
      getDownloadUrl: vi.fn(async () => {
        throw new ApiError(403, "ACCESS_DENIED", "Forbidden");
      }),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");
    await user.click(screen.getByRole("button", { name: "Preview" }));
    expect(await screen.findByText("You do not have permission to access this organisation document."))
      .toBeInTheDocument();
  });
});

describe("fact review", () => {
  it("accepts a fact through the API and refreshes the original/current values", async () => {
    const user = userEvent.setup();
    let currentFact = makeFact();
    const api = createApi({
      listDocuments: vi.fn(async () => [makeDocument()]),
      listFacts: vi.fn(async () => [currentFact]),
      reviewFact: vi.fn(async (_org, _doc, _version, _factId, action) => {
        currentFact = {
          ...currentFact,
          currentValue: currentFact.originalValue,
          reviewStatus: action === "ACCEPT" ? "ACCEPTED" : currentFact.reviewStatus,
        };
        return currentFact;
      }),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");
    await user.click(screen.getByRole("button", { name: "Review facts" }));
    const card = screen.getByText("Revenue").closest("article");
    expect(card).not.toBeNull();
    await user.click(within(card as HTMLElement).getByRole("button", { name: /Accept/ }));

    expect(await within(card as HTMLElement).findByText("Accepted")).toBeInTheDocument();
    expect(api.reviewFact).toHaveBeenCalledWith(
      "org-1",
      "document-1",
      "version-1",
      "fact-1",
      "ACCEPT",
      undefined,
      undefined,
    );
    expect(within(card as HTMLElement).getByText("Original extracted value")).toBeInTheDocument();
  });

  it("corrects a value with a reason while preserving the original extraction", async () => {
    const user = userEvent.setup();
    let currentFact = makeFact();
    const api = createApi({
      listDocuments: vi.fn(async () => [makeDocument()]),
      listFacts: vi.fn(async () => [currentFact]),
      reviewFact: vi.fn(async (_org, _doc, _version, _factId, action, correctedValue) => {
        currentFact = {
          ...currentFact,
          currentValue: correctedValue ?? null,
          reviewStatus: action === "CORRECT" ? "CORRECTED" : currentFact.reviewStatus,
        };
        return currentFact;
      }),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");
    await user.click(screen.getByRole("button", { name: "Review facts" }));
    const card = screen.getByText("Revenue").closest("article") as HTMLElement;
    await user.clear(within(card).getByLabelText("Corrected value for Revenue"));
    await user.type(within(card).getByLabelText("Corrected value for Revenue"), "125");
    await user.type(within(card).getByLabelText("Review reason for Revenue"), "Checked against audited schedule");
    await user.click(within(card).getByRole("button", { name: /Correct/ }));

    expect(api.reviewFact).toHaveBeenCalledWith(
      "org-1",
      "document-1",
      "version-1",
      "fact-1",
      "CORRECT",
      125,
      "Checked against audited schedule",
    );
    expect(await within(card).findByText("125")).toBeInTheDocument();
    expect(within(card).getByText("100")).toBeInTheDocument();
    expect(within(card).getByText("Corrected")).toBeInTheDocument();
  });

  it("requires a rejection reason and submits rejection to the backend", async () => {
    const user = userEvent.setup();
    const api = createApi({
      listDocuments: vi.fn(async () => [makeDocument()]),
      listFacts: vi.fn(async () => [makeFact()]),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");
    await user.click(screen.getByRole("button", { name: "Review facts" }));
    const card = screen.getByText("Revenue").closest("article") as HTMLElement;
    await user.click(within(card).getByRole("button", { name: /Reject/ }));
    expect(within(card).getByText("Add a reason for correcting or rejecting this fact.")).toBeInTheDocument();
    expect(api.reviewFact).not.toHaveBeenCalled();

    await user.type(within(card).getByLabelText("Review reason for Revenue"), "Not supported by source");
    await user.click(within(card).getByRole("button", { name: /Reject/ }));
    expect(api.reviewFact).toHaveBeenCalledWith(
      "org-1",
      "document-1",
      "version-1",
      "fact-1",
      "REJECT",
      undefined,
      "Not supported by source",
    );
  });

  it.each([
    [401, "Your sign-in session is no longer valid. Sign in again to continue."],
    [403, "You do not have permission to access this organisation document."],
  ])("shows backend %s authorization failures without treating review as successful", async (status, message) => {
    const user = userEvent.setup();
    const api = createApi({
      listDocuments: vi.fn(async () => [makeDocument()]),
      listFacts: vi.fn(async () => [makeFact()]),
      reviewFact: vi.fn(async () => {
        throw new ApiError(status, status === 401 ? "UNAUTHENTICATED" : "ACCESS_DENIED", "Denied");
      }),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");
    await user.click(screen.getByRole("button", { name: "Review facts" }));
    const card = screen.getByText("Revenue").closest("article") as HTMLElement;
    await user.click(within(card).getByRole("button", { name: /Accept/ }));
    expect(await within(card).findByText(message)).toBeInTheDocument();
    expect(within(card).getByText("Pending Review")).toBeInTheDocument();
  });

  it("refreshes stale facts after a 409 and shows the conflict", async () => {
    const user = userEvent.setup();
    const api = createApi({
      listDocuments: vi.fn(async () => [makeDocument()]),
      listFacts: vi.fn(async () => [makeFact()]),
      reviewFact: vi.fn(async () => {
        throw new ApiError(409, "DOCUMENT_CONFLICT", "The fact has already changed.");
      }),
    });
    renderDocuments(api);
    await screen.findByText("Annual report");
    await user.click(screen.getByRole("button", { name: "Review facts" }));
    const card = screen.getByText("Revenue").closest("article") as HTMLElement;
    await user.click(within(card).getByRole("button", { name: /Accept/ }));

    expect(await within(card).findByText(/This fact changed since it was loaded/)).toBeInTheDocument();
    expect(api.listFacts).toHaveBeenCalledTimes(2);
  });
});
