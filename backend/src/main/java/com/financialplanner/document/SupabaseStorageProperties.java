package com.financialplanner.document;

import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.supabase.storage")
public record SupabaseStorageProperties(
        String url,
        String serviceRoleKey,
        String bucket,
        long maxFileSizeBytes,
        List<String> allowedMimeTypes) {

    public SupabaseStorageProperties {
        bucket = bucket == null || bucket.isBlank() ? "company-documents" : bucket.trim();
        allowedMimeTypes = allowedMimeTypes == null ? List.of() : List.copyOf(allowedMimeTypes);
    }

    public boolean isConfigured() {
        if (url == null || url.isBlank() || serviceRoleKey == null || serviceRoleKey.isBlank()
                || !"company-documents".equals(bucket)
                || maxFileSizeBytes <= 0 || allowedMimeTypes.isEmpty()) {
            return false;
        }
        try {
            URI parsed = URI.create(url);
            boolean secureTransport = "https".equalsIgnoreCase(parsed.getScheme());
            boolean localHttp = "http".equalsIgnoreCase(parsed.getScheme())
                    && ("localhost".equalsIgnoreCase(parsed.getHost())
                            || "127.0.0.1".equals(parsed.getHost())
                            || "::1".equals(parsed.getHost()));
            return (secureTransport || localHttp) && parsed.getHost() != null;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
