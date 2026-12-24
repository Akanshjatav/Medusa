package com.medusa.core.authorization;

import static java.util.Map.entry;

import java.util.Map;

/**
 * Permissions owned by the platform itself. Keys are permanent once stored; renaming one needs a
 * migration.
 */
public final class PlatformPermissions {

    public static final String USER_READ = "platform.user.read";
    public static final String USER_CREATE = "platform.user.create";
    public static final String USER_ACTIVATE = "platform.user.activate";
    public static final String USER_DEACTIVATE = "platform.user.deactivate";
    public static final String USER_ASSIGN_ROLES = "platform.user.assign-roles";
    public static final String USER_RESET_PASSWORD = "platform.user.reset-password";
    public static final String ROLE_READ = "platform.role.read";
    public static final String ROLE_MANAGE = "platform.role.manage";

    public static final String MODULE_READ = "platform.module.read";
    public static final String MODULE_ACTIVATE = "platform.module.activate";
    public static final String MODULE_DEACTIVATE = "platform.module.deactivate";

    public static final String CONFIGURATION_READ = "platform.configuration.read";
    public static final String CONFIGURATION_UPDATE = "platform.configuration.update";

    public static final String METADATA_READ = "platform.metadata.read";
    public static final String METADATA_MANAGE = "platform.metadata.manage";
    public static final String VIEW_SHARE = "platform.view.share";
    public static final String CONFIGURATION_EXPORT = "platform.configuration.export";
    public static final String CONFIGURATION_IMPORT = "platform.configuration.import";
    public static final String EVENT_READ = "platform.event.read";
    public static final String EVENT_RETRY = "platform.event.retry";
    public static final String WEBHOOK_MANAGE = "platform.webhook.manage";
    public static final String SYSTEM_READ = "platform.system.read";

    public static final Map<String, String> DESCRIPTIONS = Map.ofEntries(
            entry(USER_READ, "View users"),
            entry(USER_CREATE, "Create users"),
            entry(USER_ACTIVATE, "Activate users"),
            entry(USER_DEACTIVATE, "Deactivate users"),
            entry(USER_ASSIGN_ROLES, "Change the roles of users"),
            entry(USER_RESET_PASSWORD, "Set a temporary password for users, who must then choose their own"),
            entry(ROLE_READ, "View roles"),
            entry(ROLE_MANAGE, "Create, change and delete the organization's roles"),
            entry(MODULE_READ, "View modules"),
            entry(MODULE_ACTIVATE, "Activate modules"),
            entry(MODULE_DEACTIVATE, "Deactivate modules"),
            entry(CONFIGURATION_READ, "View module settings"),
            entry(CONFIGURATION_UPDATE, "Change module settings"),
            entry(METADATA_READ, "View custom field definitions"),
            entry(METADATA_MANAGE, "Define, publish and retire custom fields"),
            entry(VIEW_SHARE, "Share saved list views with everyone, and change or delete shared ones"),
            entry(CONFIGURATION_EXPORT, "Export settings, custom fields and shared views to move them to another installation"),
            entry(CONFIGURATION_IMPORT, "Preview and import configuration from another installation"),
            entry(EVENT_READ, "View the delivery of events between modules"),
            entry(EVENT_RETRY, "Deliver stuck events again"),
            entry(WEBHOOK_MANAGE, "Set up webhooks that send events to other systems, and see what was sent"),
            entry(SYSTEM_READ, "View the health of the system: database, modules, events, webhooks, disk and backups"));

    private PlatformPermissions() {
    }
}
