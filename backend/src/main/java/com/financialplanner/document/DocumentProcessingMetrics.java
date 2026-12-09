package com.financialplanner.document;

public record DocumentProcessingMetrics(
        int totalPages,
        int parsedPages,
        int pagesWithoutText,
        int pagesProcessedWithOcr,
        int totalChunks,
        int processedChunks,
        int failedChunks,
        int factsGenerated,
        int factsAccepted,
        int factsRejected,
        String rejectionReasonsJson) {

    public static DocumentProcessingMetrics empty() {
        return new DocumentProcessingMetrics(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, "{}");
    }
}
