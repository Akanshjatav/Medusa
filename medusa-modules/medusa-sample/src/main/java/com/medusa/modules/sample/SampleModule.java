package com.medusa.modules.sample;

import com.medusa.contracts.module.ConfigurationConstraints;
import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ConfigurationScope;
import com.medusa.contracts.module.ConfigurationType;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Tells the platform what this module is and what it adds. All keys are permanent. */
@Component
public class SampleModule implements PlatformModule {

    public static final String ID = "medusa-sample";

    public static final String RECORD_READ = "sample.record.read";
    public static final String RECORD_CREATE = "sample.record.create";

    public static final String RECORDS_ENABLED = "sample.records.enabled";
    public static final String RECORDS_PAGE_SIZE = "sample.records.pageSize";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(
                ID, "Sample", "A small example of a module: a list of records.", "1.0.0", PlatformContract.VERSION);
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(RECORD_READ, "View sample records"),
                new PermissionDefinition(RECORD_CREATE, "Create sample records"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(new NavigationDefinition(ID, "sample.records", "Sample records", RECORD_READ));
    }

    @Override
    public List<ConfigurationDefinition> configurations() {
        Set<ConfigurationScope> scopes = Set.of(ConfigurationScope.PLATFORM, ConfigurationScope.ORGANIZATION);
        return List.of(
                new ConfigurationDefinition(RECORDS_ENABLED, "Allow new records", ConfigurationType.BOOLEAN,
                        "true", true, scopes, ConfigurationConstraints.none()),
                new ConfigurationDefinition(RECORDS_PAGE_SIZE, "Records per page", ConfigurationType.INTEGER,
                        "20", true, scopes, ConfigurationConstraints.range(1, 100)));
    }
}
