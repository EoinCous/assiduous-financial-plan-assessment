package com.financialplanner.document;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({DocumentUploadProperties.class, SupabaseStorageProperties.class})
public class DocumentConfiguration {
}
