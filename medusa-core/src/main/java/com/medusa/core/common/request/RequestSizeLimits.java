package com.medusa.core.common.request;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * The largest request bodies the API reads. Nothing it takes comes near the ordinary limit; a
 * configuration import carries a whole package, so it may be larger.
 *
 * @param maxBody the largest body of an ordinary request, 1 MB unless set
 * @param maxImport the largest configuration package to preview or import, 10 MB unless set
 */
@ConfigurationProperties("medusa.http")
public record RequestSizeLimits(DataSize maxBody, DataSize maxImport) {

    public RequestSizeLimits {
        maxBody = maxBody == null ? DataSize.ofMegabytes(1) : maxBody;
        maxImport = maxImport == null ? DataSize.ofMegabytes(10) : maxImport;
    }
}
