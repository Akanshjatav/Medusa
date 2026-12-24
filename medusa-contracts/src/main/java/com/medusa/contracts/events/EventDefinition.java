package com.medusa.contracts.events;

import java.util.regex.Pattern;

/**
 * An event type a module publishes to the outbox and lets administrators send to other systems
 * through webhooks. Since contract 1.8.
 *
 * @param type such as {@code procurement.goods-receipt.posted}; never change it once in use
 * @param description one sentence for administrators, such as "A goods receipt was posted"
 */
public record EventDefinition(String type, String description) {

    private static final Pattern TYPE = Pattern.compile("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+");

    public EventDefinition {
        if (type == null || type.length() > 100 || !TYPE.matcher(type).matches()) {
            throw new IllegalArgumentException("An event type is lower case words joined by dots, at most 100"
                    + " characters, such as sales.return.posted: " + type);
        }
        if (description == null || description.isBlank() || description.length() > 200) {
            throw new IllegalArgumentException("An event needs a description of up to 200 characters: " + type);
        }
    }
}
