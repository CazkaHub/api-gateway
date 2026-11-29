package com.cazka.gateway.security;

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
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class RsaJwtVerifier {

    private final RSAPublicKey publicKey;
    private final String issuer;

    public RsaJwtVerifier(GatewayProperties properties) {
        GatewayProperties.Jwt jwt = properties.getSecurity().getJwt();
        this.issuer = jwt.getIssuer();
        this.publicKey = parsePublicKey(jwt.getPublicKey());
    }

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
            if (exp == null || !exp.toInstant().isAfter(Instant.now())) {
                return VerificationResult.expired();
            }
            UUID userId = UUID.fromString(claims.getSubject());
            String username = claims.getStringClaim("username");
            String role = claims.getStringClaim("role");
            if (username == null
                    || username.isBlank()
                    || (!"OWNER".equals(role) && !"OPERATOR".equals(role))) {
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

    public static class VerificationResult {

        private final JwtPrincipal principal;
        private final String errorCode;

        private VerificationResult(JwtPrincipal principal, String errorCode) {
            this.principal = principal;
            this.errorCode = errorCode;
        }

        public static VerificationResult valid(JwtPrincipal principal) {
            return new VerificationResult(principal, null);
        }

        public static VerificationResult expired() {
            return new VerificationResult(null, "ERR_TOKEN_EXPIRED");
        }

        public static VerificationResult unauthorized() {
            return new VerificationResult(null, "ERR_UNAUTHORIZED");
        }

        public boolean isValid() {
            return principal != null;
        }

        public JwtPrincipal getPrincipal() {
            return principal;
        }

        public String getErrorCode() {
            return errorCode;
        }
    }
}
