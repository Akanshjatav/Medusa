package com.medusa.core.authentication.service;

import com.medusa.core.common.exception.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Failed logins per network address, in memory on this instance, so one address cannot try many
 * usernames quickly (decision 56). At most {@link #ADDRESSES} addresses are remembered; the one
 * unused longest is forgotten first.
 */
@Component
class AddressThrottle {

    static final int ADDRESSES = 10_000;

    private final LoginLimits limits;
    private final Clock clock;
    private final Map<String, Deque<Instant>> failures = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Deque<Instant>> eldest) {
            return size() > ADDRESSES;
        }
    };

    AddressThrottle(LoginLimits limits, Clock clock) {
        this.limits = limits;
        this.clock = clock;
    }

    /** Refuses with 429 while the address has failed too often lately. */
    synchronized void check(String address) {
        Deque<Instant> recent = recent(address);
        if (recent != null && recent.size() >= limits.addressFailures()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Too many failed logins from your network. Try again later.");
        }
    }

    synchronized void failed(String address) {
        Deque<Instant> recent = recent(address);
        if (recent == null) {
            recent = new ArrayDeque<>();
            failures.put(address, recent);
        }
        recent.addLast(clock.instant());
        while (recent.size() > limits.addressFailures()) {
            recent.removeFirst();
        }
    }

    private Deque<Instant> recent(String address) {
        Deque<Instant> recent = failures.get(address);
        if (recent == null) {
            return null;
        }
        Instant since = clock.instant().minus(limits.addressWindow());
        while (!recent.isEmpty() && !recent.peekFirst().isAfter(since)) {
            recent.removeFirst();
        }
        if (recent.isEmpty()) {
            failures.remove(address);
            return null;
        }
        return recent;
    }
}
