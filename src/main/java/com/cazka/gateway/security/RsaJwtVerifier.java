package com.cazka.gateway.security;

import com.cazka.gateway.common.error.GatewayErrorCodes;
import com.cazka.gateway.config.GatewayProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.text.ParseException;
import java.time.Clock;
import java.util.Base64;
import java.util.Date;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Verifies RS256 bearer access JWTs issued by {@code auth-service} at the API Gateway edge.
 *
 * <p>Validates the {@code RS256} algorithm header, RSA signature against the configured X.509
 * public key, issuer ({@code iss}), expiration ({@code exp}), and required CAZKA claims ({@code
 * sub}, {@code username}, and {@code role} in {@code OWNER}/{@code OPERATOR}).
 */
@Service
public class RsaJwtVerifier {

    private static final String CLAIM_USERNAME = "username";
    private static final String CLAIM_ROLE = "role";
    private static final Set<String> ALLOWED_ROLES = Set.of("OWNER", "OPERATOR");

    private final RSAPublicKey publicKey;
    private final String issuer;
    private final Clock clock;

    @Autowired
    public RsaJwtVerifier(GatewayProperties properties, Clock clock) {
        GatewayProperties.Jwt jwt = properties.getSecurity().getJwt();
        this.issuer = jwt.getIssuer();
        this.publicKey = parsePublicKey(jwt.getPublicKey());
        this.clock = clock;
    }

    /**
     * Parses and verifies the given compact JWT string.
     *
     * @param token raw bearer access token without the {@code Bearer } prefix
     * @return {@link VerificationResult} containing either the validated {@link JwtPrincipal} or a
     *     CAZKA error code ({@code ERR_TOKEN_EXPIRED} / {@code ERR_UNAUTHORIZED})
     */
    public VerificationResult verify(String token) {
        if (token == null || token.isBlank()) {
            return VerificationResult.unauthorized();
        }
        try {
            SignedJWT signedJwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.RS256.equals(signedJwt.getHeader().getAlgorithm())) {
                return VerificationResult.unauthorized();
            }
            if (!signedJwt.verify(new RSASSAVerifier(publicKey))) {
                return VerificationResult.unauthorized();
            }
            JWTClaimsSet claims = signedJwt.getJWTClaimsSet();
            if (issuer != null && !issuer.isBlank() && !issuer.equals(claims.getIssuer())) {
                return VerificationResult.unauthorized();
            }
            Date exp = claims.getExpirationTime();
            if (exp == null || !exp.toInstant().isAfter(clock.instant())) {
                return VerificationResult.expired();
            }
            UUID userId = UUID.fromString(claims.getSubject());
            String username = claims.getStringClaim(CLAIM_USERNAME);
            String role = claims.getStringClaim(CLAIM_ROLE);
            if (username == null
                    || username.isBlank()
                    || role == null
                    || !ALLOWED_ROLES.contains(role)) {
                return VerificationResult.unauthorized();
            }
            return VerificationResult.valid(new JwtPrincipal(userId, username, role));
        } catch (ParseException | JOSEException | IllegalArgumentException ex) {
            return VerificationResult.unauthorized();
        }
    }

    private RSAPublicKey parsePublicKey(String pem) {
        if (pem == null || pem.isBlank()) {
            throw new IllegalStateException(
                    "Required JWT public key (cazka.security.jwt.public-key) is missing");
        }
        try {
            String normalized =
                    pem.replace("\\n", "\n")
                            .replace("-----BEGIN PUBLIC KEY-----", "")
                            .replace("-----END PUBLIC KEY-----", "")
                            .replaceAll("\\s+", "");
            byte[] decoded = Base64.getDecoder().decode(normalized);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            return (RSAPublicKey) keyFactory.generatePublic(new X509EncodedKeySpec(decoded));
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Invalid RSA X.509 public key configuration for RS256 verification", ex);
        }
    }

    /** Immutable outcome of an RS256 JWT verification attempt. */
    @Value
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    public static class VerificationResult {

        JwtPrincipal principal;
        String errorCode;

        public static VerificationResult valid(JwtPrincipal principal) {
            return new VerificationResult(principal, null);
        }

        public static VerificationResult expired() {
            return new VerificationResult(null, GatewayErrorCodes.TOKEN_EXPIRED);
        }

        public static VerificationResult unauthorized() {
            return new VerificationResult(null, GatewayErrorCodes.UNAUTHORIZED);
        }

        public boolean isValid() {
            return principal != null;
        }
    }
}
