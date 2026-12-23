package com.medusa.core.transfer;

import com.medusa.core.common.exception.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Writes and reads package files: {@code {"content": {...}, "signature": "hmac-sha256:..."}}. The
 * signature covers a canonical form of the content (keys sorted, numbers written plainly), so
 * reformatting the file does not break it but changing any value does.
 */
final class PackageCodec {

    static final int MAX_CHARACTERS = 1_000_000;
    private static final String PREFIX = "hmac-sha256:";
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build();

    private PackageCodec() {
    }

    static String write(ConfigurationPackage content, String key) {
        JsonNode tree = JSON.valueToTree(content);
        ObjectNode file = JSON.createObjectNode();
        file.set("content", tree);
        file.put("signature", sign(tree, key));
        return JSON.writeValueAsString(file);
    }

    /** @throws ApiException if the text is not a package, or not one signed with this key */
    static ConfigurationPackage read(String text, String key) {
        if (text == null || text.length() > MAX_CHARACTERS) {
            throw invalid("A configuration package has at most " + MAX_CHARACTERS + " characters.");
        }
        JsonNode file;
        try {
            file = JSON.readTree(text);
        } catch (JacksonException exception) {
            throw invalid("This file is not a configuration package.");
        }
        JsonNode content = file.path("content");
        JsonNode signature = file.path("signature");
        if (!file.isObject() || file.size() != 2 || !content.isObject() || !signature.isString()) {
            throw invalid("This file is not a configuration package.");
        }
        if (!MessageDigest.isEqual(sign(content, key).getBytes(StandardCharsets.UTF_8),
                signature.asString().getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "PACKAGE_NOT_TRUSTED",
                    "This package was changed after it was exported, or exported by an installation with a"
                            + " different transfer key. Nothing was imported.");
        }
        if (!ConfigurationPackage.FORMAT.equals(content.path("format").asString(""))
                || content.path("formatVersion").asInt(0) != ConfigurationPackage.FORMAT_VERSION) {
            throw invalid("This package has a format that this version of MEDUSA cannot read.");
        }
        try {
            ConfigurationPackage read = JSON.treeToValue(content, ConfigurationPackage.class);
            if (read.source() == null || read.settings() == null || read.customFields() == null
                    || read.savedViews() == null) {
                throw invalid("This package is incomplete.");
            }
            if (read.sections() != null && read.sections().stream().anyMatch(java.util.Objects::isNull)) {
                throw invalid("This package is incomplete.");
            }
            return read;
        } catch (JacksonException exception) {
            throw invalid("This package has an entry this version of MEDUSA does not know.");
        }
    }

    /** Text that means the same for equal values, for comparing settings. */
    static String canonical(Object value) {
        StringBuilder out = new StringBuilder();
        canonical(JSON.valueToTree(value), out);
        return out.toString();
    }

    private static String sign(JsonNode content, String key) {
        StringBuilder text = new StringBuilder();
        canonical(content, text);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return PREFIX + Base64.getEncoder()
                    .encodeToString(mac.doFinal(text.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HmacSHA256 is not available", exception);
        }
    }

    private static void canonical(JsonNode node, StringBuilder out) {
        if (node.isObject()) {
            Map<String, JsonNode> sorted = new TreeMap<>();
            node.properties().forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
            out.append('{');
            List<String> parts = new ArrayList<>();
            sorted.forEach((name, value) -> {
                StringBuilder part = new StringBuilder(JSON.writeValueAsString(name)).append(':');
                canonical(value, part);
                parts.add(part.toString());
            });
            out.append(String.join(",", parts)).append('}');
        } else if (node.isArray()) {
            out.append('[');
            for (int i = 0; i < node.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                canonical(node.get(i), out);
            }
            out.append(']');
        } else if (node.isNumber()) {
            out.append(node.decimalValue().stripTrailingZeros().toPlainString());
        } else if (node.isNull() || node.isMissingNode()) {
            out.append("null");
        } else {
            out.append(JSON.writeValueAsString(node));
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_PACKAGE", message);
    }
}
