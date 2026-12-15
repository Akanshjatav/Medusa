package com.medusa.core.authentication.jwt;

import com.medusa.core.instance.InstanceProperties;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/**
 * Issues access tokens that identify the user only. Roles and permissions are read from the
 * database on each request, so changes to them apply at once.
 */
@Component
public class AccessTokenIssuer {

    private final JwtEncoder encoder;
    private final InstanceProperties instance;
    private final JwtProperties properties;

    AccessTokenIssuer(JwtEncoder encoder, InstanceProperties instance, JwtProperties properties) {
        this.encoder = encoder;
        this.instance = instance;
        this.properties = properties;
    }

    public Jwt issue(UUID userId) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .id(UUID.randomUUID().toString())
                .issuer(instance.publicBaseUrl().toString())
                .audience(List.of(instance.id()))
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTokenLifetime()))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims));
    }
}
