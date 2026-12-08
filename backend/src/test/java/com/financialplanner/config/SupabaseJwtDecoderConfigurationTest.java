package com.financialplanner.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.mock.env.MockEnvironment;

class SupabaseJwtDecoderConfigurationTest {

    private static final String ISSUER = "https://issuer.test.invalid/auth/v1";
    private static final String AUDIENCE = "authenticated";
    private static final String SECRET = "a-test-hs256-secret-of-at-least-32-bytes";

    @Test
    void validatesHs256TokensWithTheConfiguredSecret() throws Exception {
        JwtDecoder decoder = decoder(SECRET);
        String jwt = hs256Token(SECRET, Instant.now().plusSeconds(120));

        assertThat(decoder.decode(jwt).getIssuer().toString()).isEqualTo(ISSUER);
    }

    @Test
    void rejectsHs256TokensSignedWithAnotherSecret() throws Exception {
        JwtDecoder decoder = decoder(SECRET);
        String jwt = hs256Token("a-different-hs256-secret-of-at-least-32-bytes", Instant.now().plusSeconds(120));

        assertThatThrownBy(() -> decoder.decode(jwt)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsMissingOrTooShortHs256SecretsAtStartup() {
        assertThatThrownBy(() -> decoder(""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("required");
        assertThatThrownBy(() -> decoder("too-short"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 UTF-8 bytes");
    }

    @Test
    void requiresHttpsJwksOutsideTheTestProfile() {
        JwtProperties properties = new JwtProperties(
                ISSUER,
                AUDIENCE,
                "RS256",
                "http://keys.example.invalid/jwks",
                "");

        assertThatThrownBy(() -> new SupabaseJwtDecoderConfiguration()
                .jwtDecoder(properties, new MockEnvironment()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HTTPS");
    }

    private JwtDecoder decoder(String secret) {
        JwtProperties properties = new JwtProperties(
                ISSUER,
                AUDIENCE,
                "HS256",
                "",
                secret);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        return new SupabaseJwtDecoderConfiguration().jwtDecoder(properties, environment);
    }

    private String hs256Token(String secret, Instant expiresAt) throws JOSEException {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject(UUID.randomUUID().toString())
                .audience(AUDIENCE)
                .expirationTime(Date.from(expiresAt))
                .build();
        SignedJWT signedJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).build(),
                claims);
        signedJwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return signedJwt.serialize();
    }
}
