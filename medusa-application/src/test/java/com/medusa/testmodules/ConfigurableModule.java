package com.medusa.testmodules;

import com.medusa.contracts.module.ConfigurationConstraints;
import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ConfigurationScope;
import com.medusa.contracts.module.ConfigurationType;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.List;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** A test-only module with settings, one of which an administrator must set. */
@ModuleResources(ConfigurableModule.ID)
@Configuration(proxyBeanMethods = false)
public class ConfigurableModule {

    public static final String ID = "test-configurable";
    public static final String PAGE_SIZE = "configurable.pageSize";
    public static final String ENABLED = "configurable.enabled";
    public static final String WAREHOUSE = "configurable.warehouse";

    @Bean
    PlatformModule configurable() {
        return new PlatformModule() {
            @Override
            public ModuleDescriptor descriptor() {
                return new ModuleDescriptor(
                        ID, "Configurable", "A module for tests", "1.0.0", PlatformContract.VERSION);
            }

            @Override
            public List<ConfigurationDefinition> configurations() {
                return List.of(
                        new ConfigurationDefinition(PAGE_SIZE, "Items per page", ConfigurationType.INTEGER,
                                "20", true, Set.of(ConfigurationScope.PLATFORM, ConfigurationScope.ORGANIZATION),
                                ConfigurationConstraints.range(1, 100)),
                        new ConfigurationDefinition(ENABLED, "Whether it is enabled", ConfigurationType.BOOLEAN,
                                "true", true, Set.of(ConfigurationScope.PLATFORM),
                                ConfigurationConstraints.none()),
                        new ConfigurationDefinition(WAREHOUSE, "Main warehouse", ConfigurationType.STRING,
                                null, true, Set.of(ConfigurationScope.PLATFORM),
                                ConfigurationConstraints.maxLength(10)));
            }
        };
    }
}
