package com.financialplanner.document.ocr;

import java.nio.file.Path;
import java.util.List;

@FunctionalInterface
public interface OcrCommandRunner {

    void run(List<String> command, Path workingDirectory, long timeoutSeconds);
}
