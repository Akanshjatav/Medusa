package com.medusa.modules.rules;

import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Tells the platform what this module is and what it adds. All keys are permanent. It needs no other
 * module: modules that check rules name their points through medusa-rules-api.
 */
@Component
public class RulesModule implements PlatformModule {

    public static final String ID = "medusa-rules";

    public static final String READ = "rules.read";
    public static final String MANAGE = "rules.manage";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(ID, "Business rules",
                "Rules that refuse an action or ask for a role, on conditions an administrator sets.", "1.0.0",
                PlatformContract.VERSION);
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(READ, "View business rules and their history"),
                new PermissionDefinition(MANAGE, "Create, change and switch business rules on and off"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(new NavigationDefinition(ID, "rules.rules", "Business rules", READ));
    }
}
