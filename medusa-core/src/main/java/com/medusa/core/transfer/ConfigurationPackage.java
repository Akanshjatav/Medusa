package com.medusa.core.transfer;

import com.medusa.contracts.module.ConfigurationScope;
import com.medusa.contracts.metadata.CustomFieldDefinition;
import com.medusa.contracts.metadata.CustomFieldOption;
import com.medusa.contracts.metadata.CustomFieldType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * What a configuration package holds. Everything is named by module, key and name, never by a
 * database ID, so it means the same in every installation. Business records, users, personal
 * views, drafts and secrets are never part of it. {@code sections} hold what modules move
 * themselves (decision 54); packages from before it have none.
 */
public record ConfigurationPackage(
        String format,
        int formatVersion,
        Source source,
        List<Setting> settings,
        List<Field> customFields,
        List<View> savedViews,
        List<Section> sections) {

    static final String FORMAT = "medusa.configuration";
    static final int FORMAT_VERSION = 1;

    /**
     * @param instance the installation that exported it
     * @param platformContract its platform contract version
     * @param modules its installed modules and their versions
     */
    public record Source(String instance, String platformContract, Instant exportedAt, Map<String, String> modules) {
    }

    /** A module setting, for the whole installation or for the organization of the person importing. */
    public record Setting(String module, ConfigurationScope scope, String key, String value) {
    }

    /** The published version of a custom field. */
    public record Field(String entity, String key, Definition definition) {
    }

    /** A custom field's definition without its key; {@link CustomFieldDefinition} has the rules. */
    public record Definition(
            String label,
            String description,
            CustomFieldType type,
            boolean required,
            int position,
            boolean listColumn,
            Integer maxLength,
            BigDecimal minimum,
            BigDecimal maximum,
            Integer decimalPlaces,
            List<Option> options) {

        static Definition from(CustomFieldDefinition definition) {
            return new Definition(definition.label(), definition.description(), definition.type(),
                    definition.required(), definition.position(), definition.listColumn(), definition.maxLength(),
                    definition.minimum(), definition.maximum(), definition.decimalPlaces(), definition.options()
                            .stream().map(option -> new Option(option.value(), option.label())).toList());
        }

        /** @throws IllegalArgumentException with a message for people, if it breaks a rule */
        CustomFieldDefinition toDefinition(String key) {
            return new CustomFieldDefinition(key, label, description, type, required, position, listColumn,
                    maxLength, minimum, maximum, decimalPlaces, options == null ? List.of()
                            : options.stream().map(option -> new CustomFieldOption(option.value(), option.label()))
                                    .toList());
        }
    }

    public record Option(String value, String label) {
    }

    /**
     * A shared saved view, which lands in the organization of the person importing.
     *
     * @param omitted settings left out at export because they pointed at records, whose IDs differ
     *     between installations
     */
    public record View(String list, String name, Map<String, Object> settings, List<String> omitted) {
    }

    /** The items of one kind that a module moves, such as its approval flows. */
    public record Section(String module, String kind, List<Map<String, Object>> items) {
    }
}
