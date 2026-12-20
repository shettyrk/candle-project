package com.glowandwick.security;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.*;
import com.nimbusds.jwt.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class Tokens {
    private final byte[] key;

    public Tokens(@Value("${JWT_SECRET}") String secret) {
        key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) throw new IllegalArgumentException("JWT_SECRET requires at least 32 bytes");
    }

    public String access(long id, int version) {
        return access(id, version, null);
    }

    public String access(long id, int version, UUID family) {
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder()
                .issuer("glow-and-wick")
                .subject("" + id)
                .claim("v", version)
                .claim("sid", family == null ? null : family.toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(900)))
                .build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            jwt.sign(new MACSigner(key));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    public JWTClaimsSet verify(String token) throws Exception {
        var jwt = SignedJWT.parse(token);
        var c = jwt.getJWTClaimsSet();
        if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm())
                || !jwt.verify(new MACVerifier(key))
                || !"glow-and-wick".equals(c.getIssuer())
                || !c.getExpirationTime().after(new Date())) throw new GeneralSecurityException();
        return c;
    }

    public static String opaque() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public static String digest(String s) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
