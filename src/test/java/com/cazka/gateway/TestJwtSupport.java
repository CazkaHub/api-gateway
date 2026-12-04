package com.cazka.gateway;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import lombok.experimental.UtilityClass;

/** Ephemeral RSA-2048 key pair and RS256 JWT factory used exclusively by automated tests. */
@UtilityClass
public class TestJwtSupport {

    private static final KeyPair KEY_PAIR = generateKeyPair();

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate test RSA keypair", ex);
        }
    }

    public static String publicKeyPem() {
        RSAPublicKey pub = (RSAPublicKey) KEY_PAIR.getPublic();
        String b64 = Base64.getEncoder().encodeToString(pub.getEncoded());
        return "-----BEGIN PUBLIC KEY-----\n" + b64 + "\n-----END PUBLIC KEY-----";
    }

    public static String token(String username, String role) {
        return token(UUID.randomUUID(), username, role, Instant.now().plusSeconds(3600));
    }

    public static String expiredToken(String username, String role) {
        return token(UUID.randomUUID(), username, role, Instant.now().minusSeconds(60));
    }

    public static String token(UUID userId, String username, String role, Instant expiresAt) {
        try {
            RSAPrivateKey priv = (RSAPrivateKey) KEY_PAIR.getPrivate();
            JWSHeader header =
                    new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).build();
            JWTClaimsSet claims =
                    new JWTClaimsSet.Builder()
                            .issuer("cazka-auth-service")
                            .subject(userId.toString())
                            .claim("username", username)
                            .claim("role", role)
                            .issueTime(Date.from(Instant.now()))
                            .expirationTime(Date.from(expiresAt))
                            .build();
            SignedJWT jwt = new SignedJWT(header, claims);
            jwt.sign(new RSASSASigner(priv));
            return jwt.serialize();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign test JWT", ex);
        }
    }
}
