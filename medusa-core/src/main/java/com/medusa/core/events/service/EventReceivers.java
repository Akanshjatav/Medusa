package com.medusa.core.events.service;

import com.medusa.contracts.events.EventReceiver;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** The receivers in this build, by their full name {@code moduleId:name}. */
@Component
public class EventReceivers {

    private final Map<String, EventReceiver<?>> byName;

    EventReceivers(ObjectProvider<EventReceiver<?>> receivers) {
        Map<String, EventReceiver<?>> found = new TreeMap<>();
        receivers.orderedStream().forEach(receiver -> {
            if (found.put(fullName(receiver), receiver) != null) {
                throw new IllegalStateException("Two event receivers are named " + fullName(receiver));
            }
        });
        this.byName = Collections.unmodifiableMap(found);
    }

    public static String fullName(EventReceiver<?> receiver) {
        return receiver.moduleId() + ":" + receiver.name();
    }

    /** Full names of the receivers of one event type. */
    List<String> namesFor(String type) {
        return byName.entrySet().stream()
                .filter(entry -> entry.getValue().type().equals(type))
                .map(Map.Entry::getKey)
                .toList();
    }

    Optional<EventReceiver<?>> find(String fullName) {
        return Optional.ofNullable(byName.get(fullName));
    }
}
