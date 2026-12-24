package com.medusa.core.webhooks.service;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Optional;

/**
 * Keeps webhooks from reaching machines inside the network (decision 59): outside dev a URL must be
 * https and every address of its host public, unless the host is allowed by name.
 */
final class AddressGuard {

    private final WebhookProperties properties;

    AddressGuard(WebhookProperties properties) {
        this.properties = properties;
    }

    /** Why the URL may not be used, or empty when it may. Resolves the host name. */
    Optional<String> problem(String url) {
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException exception) {
            return Optional.of("It is not a valid URL.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !(scheme.equals("http") && properties.allowPrivate())) {
            return Optional.of("It must start with https://.");
        }
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null) {
            return Optional.of("It needs a host name, and no user name or # part.");
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (properties.allowPrivate() || properties.allowedHosts().contains(host)) {
            return Optional.empty();
        }
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (isPrivate(address)) {
                    return Optional.of("Its host " + host + " is inside the network (" + address.getHostAddress()
                            + "). Add it to medusa.webhooks.allowed-hosts to allow it.");
                }
            }
        } catch (UnknownHostException exception) {
            return Optional.of("Its host " + host + " is unknown.");
        }
        return Optional.empty();
    }

    static boolean isPrivate(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet6Address) {
            // Unique local addresses, fc00::/7.
            return (bytes[0] & 0xfe) == 0xfc;
        }
        int first = bytes[0] & 0xff;
        int second = bytes[1] & 0xff;
        // Shared address space 100.64.0.0/10 and 0.0.0.0/8.
        return (first == 100 && second >= 64 && second < 128) || first == 0;
    }
}
