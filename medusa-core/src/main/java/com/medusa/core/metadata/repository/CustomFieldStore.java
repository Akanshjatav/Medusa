package com.medusa.core.metadata.repository;

import com.medusa.contracts.metadata.CustomFieldDefinition;
import com.medusa.contracts.metadata.CustomFieldOption;
import com.medusa.contracts.metadata.CustomFieldType;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Custom fields and their versions, in plain SQL so every lock is visible. */
@Repository
public class CustomFieldStore {

    public enum Status { DRAFT, PUBLISHED, SUPERSEDED }

    public record Field(UUID id, String moduleId, String entityKey, String key, Instant createdAt, UUID createdBy) {
    }

    public record Version(UUID id, UUID fieldId, int version, Status status, CustomFieldDefinition definition,
            Instant createdAt, UUID createdBy, Instant publishedAt, UUID publishedBy) {
    }

    private static final String FIELD = "select id, module_id, entity_key, field_key, created_at, created_by from custom_fields";

    private final JdbcClient jdbc;

    CustomFieldStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Field field) {
        jdbc.sql("""
                insert into custom_fields (id, module_id, entity_key, field_key, created_at, created_by)
                values (:id, :module, :entity, :key, :at, :by)""")
                .param("id", field.id()).param("module", field.moduleId()).param("entity", field.entityKey())
                .param("key", field.key()).param("at", Timestamp.from(field.createdAt()))
                .param("by", field.createdBy())
                .update();
    }

    public Optional<Field> find(UUID id) {
        return jdbc.sql(FIELD + " where id = :id").param("id", id).query(CustomFieldStore::field).optional();
    }

    /** Held until the transaction ends: changes of one field wait for each other. */
    public Optional<Field> lock(UUID id) {
        return jdbc.sql(FIELD + " where id = :id for update").param("id", id).query(CustomFieldStore::field).optional();
    }

    public boolean exists(String entityKey, String key) {
        return jdbc.sql("select count(*) from custom_fields where entity_key = :entity and lower(field_key) = lower(:key)")
                .param("entity", entityKey).param("key", key).query(Integer.class).single() > 0;
    }

    /** Ordered by key. */
    public List<Field> fields(String entityKey) {
        return jdbc.sql(FIELD + " where entity_key = :entity order by field_key")
                .param("entity", entityKey).query(CustomFieldStore::field).list();
    }

    /**
     * The published versions of an entity's fields, ordered by position and key. With
     * {@code share}, the fields are held until the transaction ends, so none can be published or
     * retired meanwhile.
     */
    public List<Version> published(String entityKey, boolean share) {
        if (share) {
            jdbc.sql("select id from custom_fields where entity_key = :entity order by id for share")
                    .param("entity", entityKey).query(UUID.class).list();
        }
        return withOptions(jdbc.sql("""
                select v.*, f.field_key from custom_field_versions v join custom_fields f on f.id = v.field_id
                where f.entity_key = :entity and v.status = 'PUBLISHED'
                order by v.position, f.field_key""").param("entity", entityKey).query(CustomFieldStore::row).list());
    }

    /** The newest first. */
    public List<Version> versions(UUID fieldId) {
        return versions(List.of(fieldId)).getOrDefault(fieldId, List.of());
    }

    /** Each field's versions, the newest first. */
    public Map<UUID, List<Version>> versions(Collection<UUID> fieldIds) {
        Map<UUID, List<Version>> byField = new HashMap<>();
        if (fieldIds.isEmpty()) {
            return byField;
        }
        for (Version version : withOptions(jdbc.sql("""
                select v.*, f.field_key from custom_field_versions v join custom_fields f on f.id = v.field_id
                where v.field_id in (:fields) order by v.version desc""")
                .param("fields", fieldIds).query(CustomFieldStore::row).list())) {
            byField.computeIfAbsent(version.fieldId(), key -> new ArrayList<>()).add(version);
        }
        return byField;
    }

    public int nextVersion(UUID fieldId) {
        return jdbc.sql("select coalesce(max(version), 0) + 1 from custom_field_versions where field_id = :field")
                .param("field", fieldId).query(Integer.class).single();
    }

    /** @param published the time and person for a version that is published at once, or null for a draft */
    public void insert(UUID fieldId, int version, CustomFieldDefinition definition, Instant now, UUID by,
            boolean published) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                insert into custom_field_versions
                    (id, field_id, version, status, label, description, type, required, position, list_column,
                     max_length, minimum, maximum, decimal_places, created_at, created_by, published_at, published_by)
                values (:id, :field, :version, :status, :label, :description, :type, :required, :position, :list,
                        :maxLength, :minimum, :maximum, :places, :at, :by, :publishedAt, :publishedBy)""")
                .param("id", id).param("field", fieldId).param("version", version)
                .param("status", published ? "PUBLISHED" : "DRAFT")
                .param("label", definition.label()).param("description", definition.description())
                .param("type", definition.type().name()).param("required", definition.required())
                .param("position", definition.position()).param("list", definition.listColumn())
                .param("maxLength", definition.maxLength()).param("minimum", definition.minimum())
                .param("maximum", definition.maximum()).param("places", definition.decimalPlaces())
                .param("at", Timestamp.from(now)).param("by", by)
                .param("publishedAt", published ? Timestamp.from(now) : null).param("publishedBy", published ? by : null)
                .update();
        int position = 0;
        for (CustomFieldOption option : definition.options()) {
            jdbc.sql("insert into custom_field_options (version_id, position, value, label) values (:v, :p, :value, :label)")
                    .param("v", id).param("p", position++).param("value", option.value()).param("label", option.label())
                    .update();
        }
    }

    public void deleteDraft(UUID versionId) {
        jdbc.sql("delete from custom_field_versions where id = :id and status = 'DRAFT'").param("id", versionId).update();
    }

    public void deleteField(UUID fieldId) {
        jdbc.sql("delete from custom_fields where id = :id").param("id", fieldId).update();
    }

    public void publish(UUID versionId, Instant now, UUID by) {
        jdbc.sql("update custom_field_versions set status = 'PUBLISHED', published_at = :at, published_by = :by where id = :id")
                .param("id", versionId).param("at", Timestamp.from(now)).param("by", by).update();
    }

    public void supersede(UUID versionId) {
        jdbc.sql("update custom_field_versions set status = 'SUPERSEDED' where id = :id").param("id", versionId).update();
    }

    private List<Version> withOptions(List<Row> rows) {
        Map<UUID, List<CustomFieldOption>> options = new HashMap<>();
        List<UUID> choices = rows.stream().filter(row -> row.type == CustomFieldType.CHOICE).map(row -> row.id).toList();
        if (!choices.isEmpty()) {
            jdbc.sql("select version_id, value, label from custom_field_options where version_id in (:ids) order by position")
                    .param("ids", choices)
                    .query((rs, n) -> options.computeIfAbsent(rs.getObject(1, UUID.class), key -> new ArrayList<>())
                            .add(new CustomFieldOption(rs.getString(2), rs.getString(3))))
                    .list();
        }
        return rows.stream().map(row -> row.version(options.getOrDefault(row.id, List.of()))).toList();
    }

    private static Field field(ResultSet rs, int rowNumber) throws SQLException {
        return new Field(rs.getObject("id", UUID.class), rs.getString("module_id"), rs.getString("entity_key"),
                rs.getString("field_key"), rs.getTimestamp("created_at").toInstant(),
                rs.getObject("created_by", UUID.class));
    }

    private static Row row(ResultSet rs, int rowNumber) throws SQLException {
        Timestamp published = rs.getTimestamp("published_at");
        return new Row(rs.getObject("id", UUID.class), rs.getObject("field_id", UUID.class), rs.getInt("version"),
                Status.valueOf(rs.getString("status")), rs.getString("field_key"), rs.getString("label"),
                rs.getString("description"), CustomFieldType.valueOf(rs.getString("type")), rs.getBoolean("required"),
                rs.getInt("position"), rs.getBoolean("list_column"), rs.getObject("max_length", Integer.class),
                rs.getBigDecimal("minimum"), rs.getBigDecimal("maximum"), rs.getObject("decimal_places", Integer.class),
                rs.getTimestamp("created_at").toInstant(), rs.getObject("created_by", UUID.class),
                published == null ? null : published.toInstant(), rs.getObject("published_by", UUID.class));
    }

    private record Row(UUID id, UUID fieldId, int version, Status status, String key, String label, String description,
            CustomFieldType type, boolean required, int position, boolean listColumn, Integer maxLength,
            BigDecimal minimum, BigDecimal maximum, Integer decimalPlaces, Instant createdAt, UUID createdBy,
            Instant publishedAt, UUID publishedBy) {

        Version version(List<CustomFieldOption> options) {
            return new Version(id, fieldId, version, status, new CustomFieldDefinition(key, label, description, type,
                    required, position, listColumn, maxLength, minimum, maximum, decimalPlaces, options),
                    createdAt, createdBy, publishedAt, publishedBy);
        }
    }
}
