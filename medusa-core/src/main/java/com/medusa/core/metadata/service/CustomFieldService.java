package com.medusa.core.metadata.service;

import com.medusa.contracts.metadata.CustomFieldDefinition;
import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.metadata.dto.CreateCustomFieldRequest;
import com.medusa.core.metadata.dto.CustomFieldDefinitionRequest;
import com.medusa.core.metadata.dto.CustomFieldResponse;
import com.medusa.core.metadata.dto.CustomFieldVersionResponse;
import com.medusa.core.metadata.dto.CustomizableEntityResponse;
import com.medusa.core.metadata.repository.CustomFieldStore;
import com.medusa.core.metadata.repository.CustomFieldStore.Field;
import com.medusa.core.metadata.repository.CustomFieldStore.Status;
import com.medusa.core.metadata.repository.CustomFieldStore.Version;
import com.medusa.core.security.CurrentUser;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Defines custom fields for the whole instance (decision 32). A field is created as a draft; only a
 * published version shows on records. Publishing, restoring an earlier version and retiring are
 * audited. A change that existing values would not fit is refused, so no stored value ever
 * becomes invalid.
 */
@Service
public class CustomFieldService {

    /** Most fields one kind of record may have, retired ones included. */
    static final int MAX_FIELDS = 100;

    private final CustomizableEntityRegistry registry;
    private final CustomFieldStore store;
    private final AuditService audit;
    private final Clock clock;

    CustomFieldService(CustomizableEntityRegistry registry, CustomFieldStore store, AuditService audit, Clock clock) {
        this.registry = registry;
        this.store = store;
        this.audit = audit;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_READ + "')")
    public List<CustomizableEntityResponse> entities() {
        return registry.all().stream().map(owned -> new CustomizableEntityResponse(owned.entity().key(),
                owned.entity().label(), owned.owner().moduleId(), owned.entity().systemFields().stream().sorted().toList()))
                .toList();
    }

    /** For forms and lists: any signed-in user may read it; it holds labels, not data. */
    @Transactional(readOnly = true)
    public List<CustomFieldDefinition> published(String entityKey) {
        entity(entityKey);
        return store.published(entityKey, false).stream().map(Version::definition).toList();
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_READ + "')")
    @Transactional(readOnly = true)
    public List<CustomFieldResponse> list(String entityKey) {
        entity(entityKey);
        List<Field> fields = store.fields(entityKey);
        Map<UUID, List<Version>> versions = store.versions(fields.stream().map(Field::id).toList());
        return fields.stream().map(field -> response(field, versions.getOrDefault(field.id(), List.of()))).toList();
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_READ + "')")
    @Transactional(readOnly = true)
    public CustomFieldResponse get(UUID id) {
        Field field = store.find(id).orElseThrow(CustomFieldService::notFound);
        return response(field, store.versions(id));
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_MANAGE + "')")
    @Transactional
    public CustomFieldResponse create(CurrentUser caller, CreateCustomFieldRequest request) {
        CustomizableEntityRegistry.Owned owned = entity(request.entity());
        CustomFieldDefinition definition = definition(request.key(), request.definition());
        if (owned.entity().systemFields().stream().anyMatch(name -> name.equalsIgnoreCase(definition.key()))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "SYSTEM_FIELD", definition.key()
                    + " is controlled by the system. Choose another key.");
        }
        if (store.exists(owned.entity().key(), definition.key())) {
            throw new ApiException(HttpStatus.CONFLICT, "CUSTOM_FIELD_EXISTS",
                    "A field with this key exists already, perhaps retired. Restore it, or choose another key.");
        }
        if (store.fields(owned.entity().key()).size() >= MAX_FIELDS) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TOO_MANY_CUSTOM_FIELDS",
                    owned.entity().label() + " already has " + MAX_FIELDS + " custom fields.");
        }
        Field field = newField(caller, owned, definition);
        return response(field, store.versions(field.id()));
    }

    /**
     * For configuration imports: saves the definition as a draft of the field with its key, new or
     * not, and publishes it, with the same checks as doing so by hand.
     */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_MANAGE + "')")
    @Transactional
    public void publishImported(CurrentUser caller, String entityKey, CustomFieldDefinition definition) {
        CustomizableEntityRegistry.Owned owned = entity(entityKey);
        Optional<Field> existing = store.fields(entityKey).stream()
                .filter(candidate -> candidate.key().equals(definition.key())).findFirst();
        UUID id;
        if (existing.isEmpty()) {
            id = create(caller, owned, definition).id();
        } else {
            Field field = store.lock(existing.get().id()).orElseThrow(CustomFieldService::notFound);
            saveDraft(caller, field, definition);
            id = field.id();
        }
        publishDraft(caller, id);
    }

    private Field create(CurrentUser caller, CustomizableEntityRegistry.Owned owned, CustomFieldDefinition definition) {
        if (owned.entity().systemFields().stream().anyMatch(name -> name.equalsIgnoreCase(definition.key()))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "SYSTEM_FIELD", definition.key()
                    + " is controlled by the system. Choose another key.");
        }
        if (store.fields(owned.entity().key()).size() >= MAX_FIELDS) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TOO_MANY_CUSTOM_FIELDS",
                    owned.entity().label() + " already has " + MAX_FIELDS + " custom fields.");
        }
        return newField(caller, owned, definition);
    }

    private Field newField(CurrentUser caller, CustomizableEntityRegistry.Owned owned, CustomFieldDefinition definition) {
        Instant now = clock.instant();
        Field field = new Field(UUID.randomUUID(), owned.owner().moduleId(), owned.entity().key(), definition.key(),
                now, caller.id());
        store.insert(field);
        store.insert(field.id(), 1, definition, now, caller.id(), false);
        record(caller, "platform.custom-field.created", field, "draft version 1");
        return field;
    }

    /** Replaces the draft, or starts one from these values. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_MANAGE + "')")
    @Transactional
    public CustomFieldResponse changeDraft(CurrentUser caller, UUID id, CustomFieldDefinitionRequest request) {
        Field field = store.lock(id).orElseThrow(CustomFieldService::notFound);
        saveDraft(caller, field, definition(field.key(), request));
        return response(field, store.versions(id));
    }

    private void saveDraft(CurrentUser caller, Field field, CustomFieldDefinition definition) {
        Optional<Version> draft = draft(store.versions(field.id()));
        int number = draft.map(Version::version).orElseGet(() -> store.nextVersion(field.id()));
        draft.ifPresent(old -> store.deleteDraft(old.id()));
        store.insert(field.id(), number, definition, clock.instant(), caller.id(), false);
        record(caller, "platform.custom-field.draft-saved", field, "version " + number);
    }

    /** @return the field, or empty when it was only ever a draft and is now gone */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_MANAGE + "')")
    @Transactional
    public Optional<CustomFieldResponse> discardDraft(CurrentUser caller, UUID id) {
        Field field = store.lock(id).orElseThrow(CustomFieldService::notFound);
        List<Version> versions = store.versions(id);
        Version draft = draft(versions).orElseThrow(() -> conflict("NO_DRAFT", "This field has no draft."));
        store.deleteDraft(draft.id());
        record(caller, "platform.custom-field.draft-discarded", field, "version " + draft.version());
        if (versions.size() == 1) {
            store.deleteField(id);
            return Optional.empty();
        }
        return Optional.of(response(field, store.versions(id)));
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_MANAGE + "')")
    @Transactional
    public CustomFieldResponse publish(CurrentUser caller, UUID id) {
        return publishDraft(caller, id);
    }

    private CustomFieldResponse publishDraft(CurrentUser caller, UUID id) {
        Field field = store.lock(id).orElseThrow(CustomFieldService::notFound);
        List<Version> versions = store.versions(id);
        Version draft = draft(versions).orElseThrow(() -> conflict("NO_DRAFT", "This field has no draft to publish."));
        requireFits(field, draft.definition());
        published(versions).ifPresent(old -> store.supersede(old.id()));
        store.publish(draft.id(), clock.instant(), caller.id());
        record(caller, "platform.custom-field.published", field, "version " + draft.version());
        return response(field, store.versions(id));
    }

    /** Publishes a copy of an earlier version as the newest one. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_MANAGE + "')")
    @Transactional
    public CustomFieldResponse restore(CurrentUser caller, UUID id, int number) {
        Field field = store.lock(id).orElseThrow(CustomFieldService::notFound);
        List<Version> versions = store.versions(id);
        if (draft(versions).isPresent()) {
            throw conflict("DRAFT_PENDING", "Publish or discard the draft first.");
        }
        Version earlier = versions.stream().filter(version -> version.version() == number).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "There is no such version."));
        if (earlier.status() != Status.SUPERSEDED) {
            throw conflict("VERSION_IS_CURRENT", "This version is published already.");
        }
        requireFits(field, earlier.definition());
        published(versions).ifPresent(old -> store.supersede(old.id()));
        int newest = store.nextVersion(id);
        store.insert(id, newest, earlier.definition(), clock.instant(), caller.id(), true);
        record(caller, "platform.custom-field.restored", field, "version " + number + " as version " + newest);
        return response(field, store.versions(id));
    }

    /** Hides the field and keeps its values, so restoring a version brings them back. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.METADATA_MANAGE + "')")
    @Transactional
    public CustomFieldResponse retire(CurrentUser caller, UUID id) {
        Field field = store.lock(id).orElseThrow(CustomFieldService::notFound);
        Version current = published(store.versions(id))
                .orElseThrow(() -> conflict("NOT_PUBLISHED", "Only a published field can be retired."));
        store.supersede(current.id());
        record(caller, "platform.custom-field.retired", field, "version " + current.version());
        return response(field, store.versions(id));
    }

    /** Every stored value must be valid under the new version as it is; nothing is converted. */
    private void requireFits(Field field, CustomFieldDefinition definition) {
        CustomizableEntityRegistry.Owned owned = entity(field.entityKey());
        long rejected = owned.owner().countRejected(field.entityKey(), field.key(), definition::accepts);
        if (rejected > 0) {
            throw conflict("CUSTOM_FIELD_INCOMPATIBLE", rejected + (rejected == 1 ? " record has" : " records have")
                    + " a value for " + definition.label() + " that this version does not allow. Change those"
                    + " records first, or keep the type and limits wide enough.");
        }
    }

    private CustomizableEntityRegistry.Owned entity(String key) {
        return registry.find(key).orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT,
                "UNKNOWN_ENTITY", "No installed module lets this kind of record have custom fields."));
    }

    private static CustomFieldDefinition definition(String key, CustomFieldDefinitionRequest request) {
        try {
            return request.toDefinition(key);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_CUSTOM_FIELD",
                    exception.getMessage() + ".");
        }
    }

    private void record(CurrentUser caller, String action, Field field, String detail) {
        audit.record(action, caller.id(), caller.organizationId(),
                "custom-field:" + field.entityKey() + "." + field.key(), detail);
    }

    private static Optional<Version> draft(List<Version> versions) {
        return versions.stream().filter(version -> version.status() == Status.DRAFT).findFirst();
    }

    private static Optional<Version> published(List<Version> versions) {
        return versions.stream().filter(version -> version.status() == Status.PUBLISHED).findFirst();
    }

    private static CustomFieldResponse response(Field field, List<Version> versions) {
        Optional<Version> published = published(versions);
        String status = published.isPresent() ? "PUBLISHED"
                : versions.stream().anyMatch(version -> version.status() == Status.SUPERSEDED) ? "RETIRED" : "DRAFT";
        return new CustomFieldResponse(field.id(), field.entityKey(), field.moduleId(), field.key(), status,
                published.map(CustomFieldService::version).orElse(null),
                draft(versions).map(CustomFieldService::version).orElse(null),
                versions.stream().map(CustomFieldService::version).toList(), field.createdAt());
    }

    private static CustomFieldVersionResponse version(Version version) {
        return new CustomFieldVersionResponse(version.version(), version.status().name(), version.definition(),
                version.createdAt(), version.createdBy(), version.publishedAt(), version.publishedBy());
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "There is no such custom field.");
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }
}
