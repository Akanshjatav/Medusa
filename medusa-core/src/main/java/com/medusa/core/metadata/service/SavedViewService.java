package com.medusa.core.metadata.service;

import com.medusa.core.audit.service.AuditService;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.metadata.dto.CreateSavedViewRequest;
import com.medusa.core.metadata.dto.SavedViewRequest;
import com.medusa.core.metadata.dto.SavedViewResponse;
import com.medusa.core.security.CurrentUser;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Saved views of lists (decision 33). Everyone may keep their own views; sharing one with the
 * whole organization, and changing or deleting a shared one, needs {@code platform.view.share}.
 * Views never leave the caller's organization. Only shared views are audited: personal ones are
 * nobody else's business.
 */
@Service
public class SavedViewService {

    static final int MAX_PERSONAL = 50;
    static final int MAX_SHARED = 100;
    private static final Pattern LIST = Pattern.compile("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+");
    private static final Pattern SETTING = Pattern.compile("[A-Za-z][A-Za-z0-9_:.-]{0,59}");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Clock clock;

    SavedViewService(JdbcClient jdbc, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    /** The caller's own views and the shared ones, shared first, then by name. */
    @Transactional(readOnly = true)
    public List<SavedViewResponse> list(CurrentUser caller, boolean mayShare, String list) {
        requireList(list);
        return jdbc.sql(SELECT + """
                where v.organization_id = :organization and v.list_key = :list
                    and (v.shared or v.owner_id = :caller)
                order by v.shared desc, lower(v.name), v.id""")
                .param("organization", caller.organizationId()).param("list", list).param("caller", caller.id())
                .query((rs, row) -> response(rs, caller, mayShare)).list();
    }

    @Transactional
    public SavedViewResponse create(CurrentUser caller, boolean mayShare, CreateSavedViewRequest request) {
        SavedViewRequest view = request.view();
        return create(caller, mayShare, request.list(), view.name(), view.shared(), view.settings());
    }

    @Transactional
    public SavedViewResponse create(CurrentUser caller, boolean mayShare, String list, String viewName,
            boolean shared, Map<String, Object> viewSettings) {
        requireList(list);
        String name = name(viewName);
        String settings = settings(viewSettings);
        requireMayShare(shared, mayShare);
        lockLists(caller, list);
        int count = jdbc.sql("""
                select count(*) from saved_views where organization_id = :organization and list_key = :list
                    and (case when :shared then shared else not shared and owner_id = :caller end)""")
                .param("organization", caller.organizationId()).param("list", list)
                .param("shared", shared).param("caller", caller.id()).query(Integer.class).single();
        if (count >= (shared ? MAX_SHARED : MAX_PERSONAL)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TOO_MANY_VIEWS",
                    "There are already " + count + (shared ? " shared views" : " views of yours")
                            + " for this list. Delete one first.");
        }
        requireFreeName(caller, list, name, shared, null);
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.sql("""
                insert into saved_views (id, organization_id, list_key, owner_id, name, shared, settings,
                    created_at, updated_at)
                values (:id, :organization, :list, :owner, :name, :shared, cast(:settings as jsonb), :now, :now)""")
                .param("id", id).param("organization", caller.organizationId()).param("list", list)
                .param("owner", caller.id()).param("name", name).param("shared", shared)
                .param("settings", settings).param("now", now).update();
        if (shared) {
            record(caller, "platform.saved-view.shared", id, list, name);
        }
        return get(caller, mayShare, id);
    }

    @Transactional
    public SavedViewResponse update(CurrentUser caller, boolean mayShare, UUID id, SavedViewRequest view) {
        return update(caller, mayShare, id, view.name(), view.shared(), view.settings());
    }

    @Transactional
    public SavedViewResponse update(CurrentUser caller, boolean mayShare, UUID id, String viewName, boolean shared,
            Map<String, Object> viewSettings) {
        Stored stored = lockEditable(caller, mayShare, id);
        String name = name(viewName);
        String settings = settings(viewSettings);
        if (shared != stored.shared()) {
            requireMayShare(true, mayShare);
        }
        lockLists(caller, stored.list());
        requireFreeName(caller, stored.list(), name, shared, id);
        jdbc.sql("""
                update saved_views set name = :name, shared = :shared, settings = cast(:settings as jsonb),
                    updated_at = :now where id = :id""")
                .param("id", id).param("name", name).param("shared", shared).param("settings", settings)
                .param("now", Timestamp.from(clock.instant())).update();
        if (shared || stored.shared()) {
            record(caller, shared == stored.shared() ? "platform.saved-view.changed"
                    : shared ? "platform.saved-view.shared" : "platform.saved-view.unshared",
                    id, stored.list(), name);
        }
        return get(caller, mayShare, id);
    }

    @Transactional
    public void delete(CurrentUser caller, boolean mayShare, UUID id) {
        Stored stored = lockEditable(caller, mayShare, id);
        jdbc.sql("delete from saved_views where id = :id").param("id", id).update();
        if (stored.shared()) {
            record(caller, "platform.saved-view.deleted", id, stored.list(), stored.name());
        }
    }

    /** A shared view, for moving configuration between installations. */
    public record SharedView(UUID id, String list, String name, Map<String, Object> settings) {
    }

    /** The shared views of an organization, by list and name. */
    @Transactional(readOnly = true)
    public List<SharedView> shared(UUID organizationId) {
        return jdbc.sql("""
                select id, list_key, name, settings::text from saved_views
                where organization_id = :organization and shared order by list_key, lower(name), id""")
                .param("organization", organizationId)
                .query((rs, row) -> new SharedView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        JSON.readValue(rs.getString(4), new TypeReference<LinkedHashMap<String, Object>>() { })))
                .list();
    }

    /**
     * Checks a view as {@link #create} would, without saving it.
     *
     * @throws ApiException if the list, name or settings are not allowed
     */
    public static void check(String list, String name, Map<String, Object> settings) {
        requireList(list);
        name(name);
        settings(settings == null ? Map.of() : settings);
    }

    private record Stored(String list, String name, boolean shared, UUID owner) {
    }

    /** Someone else's personal view, or one of another organization, does not exist for the caller. */
    private Stored lockEditable(CurrentUser caller, boolean mayShare, UUID id) {
        Stored stored = jdbc.sql("""
                select list_key, name, shared, owner_id from saved_views
                where id = :id and organization_id = :organization and (shared or owner_id = :caller)
                for update""")
                .param("id", id).param("organization", caller.organizationId()).param("caller", caller.id())
                .query((rs, row) -> new Stored(rs.getString(1), rs.getString(2), rs.getBoolean(3),
                        rs.getObject(4, UUID.class)))
                .optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "There is no such view."));
        if (stored.shared() && !mayShare) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED",
                    "Only people who may share views can change or delete a shared view.");
        }
        return stored;
    }

    /** Creating and renaming views of one list wait for each other, so the limits and names hold. */
    private void lockLists(CurrentUser caller, String list) {
        jdbc.sql("select pg_advisory_xact_lock(hashtext(:key))")
                .param("key", "saved-views:" + caller.organizationId() + ":" + list).query(Object.class).single();
    }

    private void requireFreeName(CurrentUser caller, String list, String name, boolean shared, UUID except) {
        int taken = jdbc.sql("""
                select count(*) from saved_views where organization_id = :organization and list_key = :list
                    and lower(name) = lower(:name) and shared = :shared
                    and (shared or owner_id = :caller) and id is distinct from cast(:except as uuid)""")
                .param("organization", caller.organizationId()).param("list", list).param("name", name)
                .param("shared", shared).param("caller", caller.id()).param("except", except)
                .query(Integer.class).single();
        if (taken > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "VIEW_NAME_TAKEN",
                    (shared ? "A shared view" : "One of your views") + " is already called " + name + ".");
        }
    }

    private static void requireMayShare(boolean shared, boolean mayShare) {
        if (shared && !mayShare) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You may not share views.");
        }
    }

    private static void requireList(String list) {
        if (list == null || list.length() > 100 || !LIST.matcher(list).matches()) {
            throw invalid("The list must be named like inventory.products.");
        }
    }

    private static String name(String name) {
        String stripped = name == null ? "" : name.strip();
        if (stripped.isEmpty() || stripped.length() > 100) {
            throw invalid("A view needs a name of 1 to 100 characters.");
        }
        return stripped;
    }

    /** Checks the settings and gives them as JSON. */
    private static String settings(Map<String, Object> settings) {
        if (settings.size() > 20) {
            throw invalid("A view keeps at most 20 settings.");
        }
        Map<String, Object> checked = new LinkedHashMap<>();
        settings.forEach((key, value) -> {
            if (!SETTING.matcher(key).matches()) {
                throw invalid("The setting name " + key + " is not allowed.");
            }
            if (value instanceof String text && text.length() > 200
                    || value instanceof List<?> items && (items.size() > 50 || items.stream()
                            .anyMatch(item -> !(item instanceof String text) || text.length() > 100))
                    || !(value instanceof String || value instanceof Number || value instanceof Boolean
                            || value instanceof List<?>)) {
                throw invalid("The setting " + key + " must be text, a number, yes/no or a short list of texts.");
            }
            checked.put(key, value);
        });
        return JSON.writeValueAsString(checked);
    }

    private SavedViewResponse get(CurrentUser caller, boolean mayShare, UUID id) {
        return jdbc.sql(SELECT + " where v.id = :id").param("id", id)
                .query((rs, row) -> response(rs, caller, mayShare)).single();
    }

    private static final String SELECT = """
            select v.id, v.list_key, v.name, v.shared, v.owner_id, u.username, v.settings::text as settings,
                v.created_at, v.updated_at
            from saved_views v join users u on u.id = v.owner_id
            """;

    private static SavedViewResponse response(java.sql.ResultSet rs, CurrentUser caller, boolean mayShare)
            throws java.sql.SQLException {
        boolean shared = rs.getBoolean("shared");
        boolean mine = caller.id().equals(rs.getObject("owner_id", UUID.class));
        Map<String, Object> settings = JSON.readValue(rs.getString("settings"),
                new TypeReference<LinkedHashMap<String, Object>>() { });
        return new SavedViewResponse(rs.getObject("id", UUID.class), rs.getString("list_key"), rs.getString("name"),
                shared, mine, shared ? mayShare : mine, rs.getString("username"), settings,
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
    }

    private void record(CurrentUser caller, String action, UUID id, String list, String name) {
        audit.record(action, caller.id(), caller.organizationId(), "saved-view:" + id, list + ": " + name);
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_VIEW", message);
    }
}
