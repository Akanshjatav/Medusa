package com.medusa.core.system.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.modules.ModuleDeclaration;
import com.medusa.core.modules.service.InstalledModules;
import com.medusa.core.system.dto.HealthCard;
import com.medusa.core.system.dto.SystemHealthResponse;
import com.medusa.core.webhooks.service.WebhookProperties;
import java.io.File;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

/**
 * Looks at each part of the system for the System health page (decision 61). Stuck events and
 * failed webhooks are AMBER: the system keeps working, someone should look. Only a database that
 * does not answer, or a disk that is nearly full, is RED.
 */
@Service
public class SystemHealthService {

    static final long GIB = 1024L * 1024 * 1024;
    private static final List<String> ORDER = List.of("RED", "AMBER", "GREEN");

    private final JdbcClient jdbc;
    private final InstalledModules installed;
    private final ModuleStatus modules;
    private final WebhookProperties webhooks;
    private final Clock clock;
    private final File disk;
    private final Duration backupAmber;
    private final Duration backupRed;

    SystemHealthService(JdbcClient jdbc, InstalledModules installed, ModuleStatus modules, WebhookProperties webhooks,
            Clock clock, @Value("${medusa.system.disk-path:.}") String diskPath,
            @Value("${medusa.system.backup-amber-after:PT26H}") Duration backupAmber,
            @Value("${medusa.system.backup-red-after:P7D}") Duration backupRed) {
        this.jdbc = jdbc;
        this.installed = installed;
        this.modules = modules;
        this.webhooks = webhooks;
        this.clock = clock;
        this.disk = new File(diskPath);
        this.backupAmber = backupAmber;
        this.backupRed = backupRed;
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.SYSTEM_READ + "')")
    public SystemHealthResponse check(AuthenticatedUser caller) {
        Instant now = clock.instant();
        List<HealthCard> cards = new ArrayList<>();
        cards.add(database());
        cards.add(modules());
        cards.add(events(caller));
        cards.add(webhooks(caller));
        cards.add(disk());
        cards.add(backup(now));
        String status = cards.stream().map(HealthCard::status)
                .min(Comparator.comparingInt(ORDER::indexOf)).orElse("GREEN");
        return new SystemHealthResponse(status, now, cards);
    }

    private HealthCard database() {
        long start = System.nanoTime();
        try {
            String version = jdbc.sql("show server_version").query(String.class).single();
            long ms = Duration.ofNanos(System.nanoTime() - start).toMillis();
            return new HealthCard("database", "Database", "GREEN", "Answering in " + ms + " ms",
                    "PostgreSQL " + version, null);
        } catch (RuntimeException e) {
            return new HealthCard("database", "Database", "RED", "Not answering",
                    "The database could not be reached: " + e.getClass().getSimpleName(), null);
        }
    }

    private HealthCard modules() {
        List<String> on = new ArrayList<>();
        List<String> off = new ArrayList<>();
        for (ModuleDeclaration module : installed.all()) {
            (modules.isActive(module.descriptor().id()) ? on : off).add(module.descriptor().name());
        }
        on.sort(null);
        off.sort(null);
        String detail = (on.isEmpty() ? "" : "On: " + String.join(", ", on) + ".")
                + (off.isEmpty() ? "" : (on.isEmpty() ? "" : " ") + "Off: " + String.join(", ", off) + ".");
        return new HealthCard("modules", "Modules", "GREEN",
                on.size() + " on, " + off.size() + " off", detail, "/admin/modules");
    }

    private HealthCard events(AuthenticatedUser caller) {
        try {
            long stuck = jdbc.sql("""
                    select count(*) from event_deliveries d join outbox_events e on e.id = d.event_id
                    where e.organization_id = :organization and d.status = 'STUCK'""")
                    .param("organization", caller.organizationId()).query(Long.class).single();
            long late = jdbc.sql("""
                    select count(*) from event_deliveries d join outbox_events e on e.id = d.event_id
                    where e.organization_id = :organization and d.status = 'PENDING'
                      and e.occurred_at < now() - interval '15 minutes'""")
                    .param("organization", caller.organizationId()).query(Long.class).single();
            if (stuck > 0) {
                return new HealthCard("events", "Events", "AMBER", plural(stuck, "stuck delivery", "stuck deliveries"),
                        "A receiver gave up on these. Look at them and try again." + lateNote(late), "/admin/events");
            }
            if (late > 0) {
                return new HealthCard("events", "Events", "AMBER", plural(late, "late delivery", "late deliveries"),
                        "Waiting more than 15 minutes; they are still being tried.", "/admin/events");
            }
            return new HealthCard("events", "Events", "GREEN", "Nothing stuck", null, "/admin/events");
        } catch (RuntimeException e) {
            return unknown("events", "Events");
        }
    }

    private HealthCard webhooks(AuthenticatedUser caller) {
        try {
            long hooks = jdbc.sql("select count(*) from webhooks where organization_id = :organization and active")
                    .param("organization", caller.organizationId()).query(Long.class).single();
            long failed = jdbc.sql("""
                    select count(*) from webhook_deliveries d join webhooks w on w.id = d.webhook_id
                    where w.organization_id = :organization and d.status = 'FAILED'""")
                    .param("organization", caller.organizationId()).query(Long.class).single();
            if (hooks > 0 && !webhooks.enabled()) {
                return new HealthCard("webhooks", "Webhooks", "AMBER", "Not sending",
                        "MEDUSA_WEBHOOK_KEY is not set, so nothing is sent to the " + plural(hooks, "webhook", "webhooks")
                                + " that are on.", "/admin/webhooks");
            }
            if (failed > 0) {
                return new HealthCard("webhooks", "Webhooks", "AMBER", plural(failed, "failed delivery", "failed deliveries"),
                        "Every try was used up. Open the webhook to see why and send them again.", "/admin/webhooks");
            }
            return new HealthCard("webhooks", "Webhooks", "GREEN",
                    hooks == 0 ? "None set up" : plural(hooks, "webhook on", "webhooks on") + ", nothing failed", null,
                    "/admin/webhooks");
        } catch (RuntimeException e) {
            return unknown("webhooks", "Webhooks");
        }
    }

    private HealthCard disk() {
        long free = disk.getUsableSpace();
        long total = disk.getTotalSpace();
        String detail = gib(free) + " free of " + gib(total);
        if (total == 0) {
            return new HealthCard("disk", "Disk space", "AMBER", "Unknown", "The disk could not be read.", null);
        }
        if (free < GIB) {
            return new HealthCard("disk", "Disk space", "RED", "Nearly full", detail, null);
        }
        if (free < 5 * GIB) {
            return new HealthCard("disk", "Disk space", "AMBER", "Getting full", detail, null);
        }
        return new HealthCard("disk", "Disk space", "GREEN", gib(free) + " free", detail, null);
    }

    private HealthCard backup(Instant now) {
        Optional<Backup> last = jdbc.sql(
                "select finished_at, file_name, size_bytes from backup_runs order by finished_at desc limit 1")
                .query((row, n) -> new Backup(row.getTimestamp(1).toInstant(), row.getString(2), row.getLong(3)))
                .optional();
        if (last.isEmpty()) {
            return new HealthCard("backup", "Backups", "AMBER", "No backup recorded",
                    "Run ops/backup.sh; it records each backup here. See ops/RECOVERY.md.", null);
        }
        Duration age = Duration.between(last.get().finishedAt(), now);
        String detail = last.get().fileName() + ", " + size(last.get().sizeBytes());
        String status = age.compareTo(backupRed) > 0 ? "RED" : age.compareTo(backupAmber) > 0 ? "AMBER" : "GREEN";
        return new HealthCard("backup", "Backups", status, "Last one " + ago(age), detail, null);
    }

    private record Backup(Instant finishedAt, String fileName, long sizeBytes) {
    }

    private static HealthCard unknown(String key, String name) {
        return new HealthCard(key, name, "AMBER", "Could not be checked", null, null);
    }

    private static String lateNote(long late) {
        return late == 0 ? "" : " " + plural(late, "more is", "more are") + " late.";
    }

    static String plural(long count, String one, String many) {
        return count + " " + (count == 1 ? one : many);
    }

    static String ago(Duration age) {
        if (age.toMinutes() < 60) {
            return Math.max(0, age.toMinutes()) + " min ago";
        }
        if (age.toHours() < 48) {
            return age.toHours() + " h ago";
        }
        return age.toDays() + " days ago";
    }

    static String gib(long bytes) {
        return String.format("%.1f GB", bytes / (double) GIB);
    }

    static String size(long bytes) {
        return bytes < 1024 * 1024 ? Math.max(1, bytes / 1024) + " KB" : String.format("%.1f MB", bytes / (1024.0 * 1024));
    }
}
