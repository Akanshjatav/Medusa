package com.medusa.contracts.module;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DefinitionsTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "Medusa-Sample", "medusa_sample", "medusa-", "-medusa", "medusa.sample", "1medusa"})
    void rejectsInvalidModuleIds(String id) {
        assertThatIllegalArgumentException().isThrownBy(() -> new ModuleDependency(id));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ModuleDescriptor(id, "Name", "Description", "1.0.0", PlatformContract.VERSION));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.0", "v1.0.0", "latest", ""})
    void rejectsInvalidModuleVersions(String version) {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ModuleDescriptor("medusa-sample", "Name", "Description", version, PlatformContract.VERSION));
    }

    @Test
    void acceptsSnapshotVersions() {
        assertThatCode(() -> new ModuleDescriptor(
                "medusa-sample", "Name", "Description", "0.1.0-SNAPSHOT", PlatformContract.VERSION))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "sample", "Sample.record", "sample..read", "sample.record.", "/sample/records"})
    void rejectsInvalidKeys(String key) {
        assertThatIllegalArgumentException().isThrownBy(() -> new PermissionDefinition(key, "Description"));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new NavigationDefinition("medusa-sample", key, "Label", "sample.record.read"));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new NavigationDefinition("medusa-sample", "sample.records", "Label", key));
    }

    @ParameterizedTest
    @CsvSource({
        "INTEGER, 20, twenty",
        "INTEGER, -5, 1.5",
        "DECIMAL, 1.50, one",
        "BOOLEAN, true, yes",
    })
    void checksConfigurationValuesAgainstTheirType(ConfigurationType type, String valid, String invalid) {
        ConfigurationDefinition definition = define(type, null, ConfigurationConstraints.none());

        assertThatCode(() -> definition.check(valid)).doesNotThrowAnyException();
        assertThatIllegalArgumentException().isThrownBy(() -> definition.check(invalid))
                .withMessageContaining("sample.records.pageSize").withMessageContaining(type.name());
    }

    @Test
    void checksConfigurationValuesAgainstTheirConstraints() {
        ConfigurationDefinition size = define(ConfigurationType.INTEGER, "20", ConfigurationConstraints.range(1, 100));
        assertThatCode(() -> size.check("100")).doesNotThrowAnyException();
        assertThatIllegalArgumentException().isThrownBy(() -> size.check("0")).withMessageContaining("at least 1");
        assertThatIllegalArgumentException().isThrownBy(() -> size.check("101")).withMessageContaining("at most 100");

        ConfigurationDefinition order = define(
                ConfigurationType.STRING, "asc", ConfigurationConstraints.oneOf("asc", "desc"));
        assertThatIllegalArgumentException().isThrownBy(() -> order.check("random")).withMessageContaining("one of");

        ConfigurationDefinition title = define(ConfigurationType.STRING, null, ConfigurationConstraints.maxLength(3));
        assertThatIllegalArgumentException().isThrownBy(() -> title.check("long")).withMessageContaining("at most 3");
        assertThatIllegalArgumentException().isThrownBy(() -> title.check(null)).withMessageContaining("a value");
    }

    @Test
    void rejectsContradictoryConfigurationDefinitions() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                define(ConfigurationType.INTEGER, "500", ConfigurationConstraints.range(1, 100)));
        assertThatIllegalArgumentException().isThrownBy(() ->
                define(ConfigurationType.BOOLEAN, null, ConfigurationConstraints.range(1, 100)));
        assertThatIllegalArgumentException().isThrownBy(() ->
                define(ConfigurationType.INTEGER, null, ConfigurationConstraints.oneOf("1")));
        assertThatIllegalArgumentException().isThrownBy(() -> ConfigurationConstraints.range(2, 1));
        assertThatIllegalArgumentException().isThrownBy(() -> new ConfigurationDefinition(
                "sample.records.pageSize", "Description", ConfigurationType.INTEGER, null, false,
                Set.of(ConfigurationScope.ORGANIZATION), ConfigurationConstraints.none()));
    }

    @Test
    void definitionsDoNotChangeWithTheCollectionsTheyWereBuiltFrom() {
        EnumSet<ConfigurationScope> scopes = EnumSet.of(ConfigurationScope.PLATFORM);
        ConfigurationDefinition definition = new ConfigurationDefinition(
                "sample.records.enabled", "Description", ConfigurationType.BOOLEAN, "true", true,
                scopes, ConfigurationConstraints.none());

        scopes.add(ConfigurationScope.ORGANIZATION);

        assertThat(definition.allowedScopes()).containsExactly(ConfigurationScope.PLATFORM);
    }

    private static ConfigurationDefinition define(
            ConfigurationType type, String defaultValue, ConfigurationConstraints constraints) {
        return new ConfigurationDefinition(
                "sample.records.pageSize", "Description", type, defaultValue, false,
                Set.of(ConfigurationScope.PLATFORM), constraints);
    }
}
