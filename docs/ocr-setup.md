# Local OCR setup

The backend uses OCRmyPDF with its Tesseract OCR engine for scanned PDF pages.
OCR runs locally in the backend worker; document PDFs are not sent to an OCR
cloud service. The searchable intermediate PDF is temporary. Only validated
page text and page anchors are persisted alongside the document's other
processing results.

## Install the runtime

On Ubuntu or Debian, install OCRmyPDF and the English Tesseract language data
in the same environment that runs the backend:

```sh
sudo apt-get update
sudo apt-get install -y ocrmypdf tesseract-ocr tesseract-ocr-eng
ocrmypdf --version
tesseract --version
tesseract --list-langs
```

For Windows development, run the backend in WSL2 or a Linux container and
install the packages inside that environment. Installing OCR tools on the
Windows host does not make them available to a backend running in WSL2 or a
container.

Install any additional Tesseract language packs required by your documents.
Set `DOCUMENT_OCR_LANGUAGES` to the corresponding Tesseract language codes,
joined with `+` (for example, `eng+fra`). English is the default.

## Configure the backend

The root `.env.example` contains these backend-only settings:

```dotenv
DOCUMENT_OCR_ENABLED=true
DOCUMENT_OCR_COMMAND=ocrmypdf
DOCUMENT_OCR_LANGUAGES=eng
DOCUMENT_OCR_MAX_PROCESSING_SECONDS=120
DOCUMENT_OCR_MAX_OUTPUT_CHARACTERS=1000000
DOCUMENT_OCR_MAX_OUTPUT_PDF_BYTES=104857600
```

`DOCUMENT_OCR_COMMAND` is the path to the OCRmyPDF executable, not a command
with extra arguments. It may be an absolute path if it is not on the backend
process's `PATH`. Tesseract must also be on the process `PATH` or otherwise
discoverable by OCRmyPDF. Restart the backend after changing the environment.

When enabled, OCRmyPDF runs with one job and Tesseract's OpenMP thread limit
set to one. The worker enforces a processing timeout and limits extracted text
and intermediate PDF size. OCR subprocess output and document contents are not
logged. Temporary OCR files are created in a private temporary directory and
removed after processing.

If OCR is intentionally disabled with `DOCUMENT_OCR_ENABLED=false`, scanned
PDFs remain in the visible `OCR_REQUIRED` state. If OCR is enabled but the
runtime is missing or fails, processing reports a visible failure instead of
claiming the document was extracted.

## Verify OCR

1. Confirm the runtime and language data using the version and language-list
   commands above.
2. Start the backend with `DOCUMENT_OCR_ENABLED=true`.
3. Upload a small, non-sensitive scanned PDF through the application.
4. Confirm the OCR stage does not fail with `OCR_RUNTIME_UNAVAILABLE`. Reaching
   fact review also requires a configured fact extractor; with Gemini disabled,
   downstream extraction may separately fail with
   `FACT_EXTRACTOR_UNAVAILABLE`.
5. Disable OCR or temporarily point `DOCUMENT_OCR_COMMAND` to a nonexistent
   executable in a non-production environment, then confirm the resulting
   status is visible and the backend does not report successful extraction.

Run OCR workers as a non-root service account. In production, apply operating
system or container CPU, memory, process-count and temporary-disk limits as an
additional boundary around untrusted PDF processing.
