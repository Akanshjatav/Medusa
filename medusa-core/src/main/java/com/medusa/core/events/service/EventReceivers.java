package com.medusa.core.events.service;

import com.medusa.contracts.events.EventReceiver;
import com.medusa.contracts.events.ReceivedEvent;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** The receivers in this build, by their full name {@code moduleId:name}. */
@Component
public class EventReceivers {

    private final Map<String, EventReceiver<?>> byName;

    EventReceivers(ObjectProvider<EventReceiver<?>> receivers, ObjectProvider<PlatformEventReceiver> platform) {
        Map<String, EventReceiver<?>> found = new TreeMap<>();
        Stream.concat(receivers.orderedStream(), platform.orderedStream().map(EventReceivers::adapt)).forEach(receiver -> {
            if (found.put(fullName(receiver), receiver) != null) {
                throw new IllegalStateException("Two event receivers are named " + fullName(receiver));
            }
        });
        this.byName = Collections.unmodifiableMap(found);
    }

    /** Lets a platform receiver take part like a module's receiver of one of its types. */
    private static EventReceiver<?> adapt(PlatformEventReceiver receiver) {
        return new PlatformAdapter(receiver);
    }

    /** Its type is the first of its types; {@link #namesFor} asks {@link #receives} instead. */
    record PlatformAdapter(PlatformEventReceiver receiver) implements EventReceiver<Map<String, Object>> {

        @Override
        public String moduleId() {
            return PlatformEventReceiver.MODULE_ID;
        }

        @Override
        public String name() {
            return receiver.name();
        }

        @Override
        public String type() {
            return "";
        }

        @Override
        @SuppressWarnings("unchecked")
        public Class<Map<String, Object>> payloadType() {
            return (Class<Map<String, Object>>) (Class<?>) Map.class;
        }

        @Override
        public void receive(ReceivedEvent<Map<String, Object>> event) {
            receiver.receive(event);
        }
    }

    private static boolean receives(EventReceiver<?> receiver, String type) {
        return receiver instanceof PlatformAdapter adapter ? adapter.receiver().types().contains(type)
                : receiver.type().equals(type);
    }

    public static String fullName(EventReceiver<?> receiver) {
        return receiver.moduleId() + ":" + receiver.name();
    }

    /** Full names of the receivers of one event type. */
    List<String> namesFor(String type) {
        return byName.entrySet().stream()
                .filter(entry -> receives(entry.getValue(), type))
                .map(Map.Entry::getKey)
                .toList();
    }

    Optional<EventReceiver<?>> find(String fullName) {
        return Optional.ofNullable(byName.get(fullName));
    }
}
