package com.financialplanner.config;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

@Configuration
public class SupabaseJwtDecoderConfiguration {

    @Bean
    JwtDecoder jwtDecoder(JwtProperties properties, Environment environment) {
        NimbusJwtDecoder decoder = createDecoder(properties, environment);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtIssuerValidator(properties.issuer()),
                timestampValidator(),
                requiredExpirationValidator(),
                audienceValidator(properties.audience()),
                uuidSubjectValidator()));
        return decoder;
    }

    private NimbusJwtDecoder createDecoder(JwtProperties properties, Environment environment) {
        return switch (properties.algorithm().toUpperCase(Locale.ROOT)) {
            case "ES256" -> NimbusJwtDecoder
                    .withJwkSetUri(requireJwksUri(properties.jwksUri(), environment))
                    .jwsAlgorithm(SignatureAlgorithm.ES256)
                    .build();
            case "RS256" -> NimbusJwtDecoder
                    .withJwkSetUri(requireJwksUri(properties.jwksUri(), environment))
                    .jwsAlgorithm(SignatureAlgorithm.RS256)
                    .build();
            case "HS256" -> hs256Decoder(properties.secret());
            default -> throw new IllegalStateException(
                    "Unsupported Supabase JWT algorithm. Supported algorithms are ES256, RS256, and HS256.");
        };
    }

    private NimbusJwtDecoder hs256Decoder(String secret) {
        String configuredSecret = requireValue(secret, "HS256 JWT secret");
        byte[] secretBytes = configuredSecret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException("The HS256 JWT secret must contain at least 32 UTF-8 bytes.");
        }
        SecretKeySpec key = new SecretKeySpec(secretBytes, "HmacSHA256");
        return NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
    }

    private JwtTimestampValidator timestampValidator() {
        return new JwtTimestampValidator(Duration.ZERO);
    }

    private OAuth2TokenValidator<Jwt> requiredExpirationValidator() {
        return jwt -> jwt.getExpiresAt() == null
                ? invalidToken("The token is missing its expiration claim.")
                : OAuth2TokenValidatorResult.success();
    }

    private OAuth2TokenValidator<Jwt> audienceValidator(String expectedAudience) {
        return jwt -> jwt.getAudience() != null && jwt.getAudience().contains(expectedAudience)
                ? OAuth2TokenValidatorResult.success()
                : invalidToken("The token audience is invalid.");
    }

    private OAuth2TokenValidator<Jwt> uuidSubjectValidator() {
        return jwt -> {
            String subject = jwt.getSubject();
            try {
                UUID parsed = UUID.fromString(subject);
                return parsed.toString().equalsIgnoreCase(subject)
                        ? OAuth2TokenValidatorResult.success()
                        : invalidToken("The token subject is invalid.");
            } catch (IllegalArgumentException | NullPointerException exception) {
                return invalidToken("The token subject is invalid.");
            }
        };
    }

    private OAuth2TokenValidatorResult invalidToken(String description) {
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", description, null));
    }

    private String requireValue(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("A " + name + " is required for the configured JWT algorithm.");
        }
        return value;
    }

    private String requireJwksUri(String jwksUri, Environment environment) {
        String configuredUri = requireValue(jwksUri, "JWKS URI");
        URI uri;
        try {
            uri = URI.create(configuredUri);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("The JWKS URI is invalid.", exception);
        }

        boolean https = "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
        boolean localTestHttp = environment.acceptsProfiles(Profiles.of("test"))
                && "http".equalsIgnoreCase(uri.getScheme())
                && ("localhost".equalsIgnoreCase(uri.getHost()) || "127.0.0.1".equals(uri.getHost()));
        if (!https && !localTestHttp) {
            throw new IllegalStateException("The JWKS URI must use HTTPS.");
        }
        return configuredUri;
    }
}
