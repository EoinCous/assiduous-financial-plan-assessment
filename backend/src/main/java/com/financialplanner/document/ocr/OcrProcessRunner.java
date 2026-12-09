package com.financialplanner.document.ocr;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

@Component
public class OcrProcessRunner implements OcrCommandRunner {

    @Override
    public void run(List<String> command, Path workingDirectory, long timeoutSeconds) {
        Process process;
        try {
            ProcessBuilder processBuilder = new ProcessBuilder(command)
                    .directory(workingDirectory.toFile())
                    .redirectErrorStream(true);
            processBuilder.environment().put("OMP_NUM_THREADS", "1");
            processBuilder.environment().put("OMP_THREAD_LIMIT", "1");
            process = processBuilder.start();
        } catch (IOException exception) {
            throw new OcrProcessingException(
                    "OCR_RUNTIME_UNAVAILABLE",
                    "The OCR runtime is not installed or configured on the backend.",
                    false,
                    exception);
        }

        AtomicReference<IOException> streamFailure = new AtomicReference<>();
        Thread outputDrainer = Thread.ofVirtual().start(() -> drainOutput(process, streamFailure));
        try {
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                terminateProcessTree(process);
                throw new OcrProcessingException(
                        "OCR_PROCESSING_TIMEOUT",
                        "OCR exceeded the configured time limit.",
                        false);
            }
            outputDrainer.join(TimeUnit.SECONDS.toMillis(2));
            if (outputDrainer.isAlive()) {
                terminateProcessTree(process);
                throw new OcrProcessingException(
                        "OCR_PROCESS_OUTPUT_TIMEOUT",
                        "The OCR runtime did not finish cleanly.",
                        false);
            }
            if (streamFailure.get() != null) {
                throw new OcrProcessingException(
                        "OCR_PROCESS_OUTPUT_FAILED",
                        "The OCR runtime output could not be read.",
                        true,
                        streamFailure.get());
            }
            if (process.exitValue() != 0) {
                throw new OcrProcessingException(
                        "OCR_PROCESSING_FAILED",
                        "OCR could not process the requested PDF pages.",
                        false);
            }
        } catch (InterruptedException exception) {
            terminateProcessTree(process);
            Thread.currentThread().interrupt();
            throw new OcrProcessingException(
                    "OCR_PROCESSING_INTERRUPTED",
                    "OCR processing was interrupted.",
                    true,
                    exception);
        } finally {
            if (process.isAlive()) {
                terminateProcessTree(process);
            }
        }
    }

    private void drainOutput(Process process, AtomicReference<IOException> streamFailure) {
        try (InputStream output = process.getInputStream()) {
            output.transferTo(OutputStream.nullOutputStream());
        } catch (IOException exception) {
            streamFailure.set(exception);
        }
    }

    private void terminateProcessTree(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }
}
