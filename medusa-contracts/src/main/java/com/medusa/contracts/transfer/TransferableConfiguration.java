package com.medusa.contracts.transfer;

import com.medusa.contracts.security.AuthenticatedUser;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Implemented by a module, as a bean, to move one kind of its configuration between installations
 * with the configuration package (decision 54), such as approval flows. Items are plain JSON
 * values and name things by key, role code or username, never by a database ID. Since contract 1.4.
 */
public interface TransferableConfiguration {

    /** The module the items belong to; they are exported and imported only while it is active. */
    String moduleId();

    /** Permanent, starting with the module's name, such as {@code workflow.flow}. */
    String kind();

    /** The permission importing a changed item needs. */
    String permission();

    /** The organization's items, in a stable order. */
    List<Map<String, Object>> export(UUID organizationId);

    /**
     * Checks the items for the caller's organization and says what importing each would do. Must
     * change nothing; the platform runs the {@link Planned#apply} actions, in order, in one
     * transaction, only when no item of the whole package is blocked.
     */
    List<Planned> plan(AuthenticatedUser caller, List<Map<String, Object>> items);

    enum Action {
        CREATE,
        UPDATE,
        UNCHANGED,
        BLOCKED
    }

    /**
     * @param detail what changes, or why it cannot be imported; may be null
     * @param apply null unless the action is CREATE or UPDATE
     */
    record Planned(String name, Action action, String detail, Runnable apply) {

        public static Planned blocked(String name, String why) {
            return new Planned(name, Action.BLOCKED, why, null);
        }

        public static Planned unchanged(String name) {
            return new Planned(name, Action.UNCHANGED, null, null);
        }
    }
}
