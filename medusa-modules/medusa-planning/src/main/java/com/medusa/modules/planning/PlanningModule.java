package com.medusa.modules.planning;

import com.medusa.contracts.module.ModuleDependency;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Tells the platform what this module is and what it adds. All keys are permanent. It needs
 * Inventory and Warehouse for stock, and Procurement for open orders and requisitions (decision 48).
 */
@Component
public class PlanningModule implements PlatformModule {

    public static final String ID = "medusa-planning";

    public static final String READ = "planning.read";
    public static final String MANAGE = "planning.manage";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(ID, "Planning",
                "Stock levels to keep per product and warehouse, and suggestions of what to reorder.", "1.0.0",
                PlatformContract.VERSION);
    }

    @Override
    public List<ModuleDependency> dependencies() {
        return List.of(new ModuleDependency("medusa-inventory", "1.0.0"), new ModuleDependency("medusa-warehouse", "1.0.0"),
                new ModuleDependency("medusa-procurement", "1.0.0"));
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(READ, "View stock levels to keep and reorder suggestions"),
                new PermissionDefinition(MANAGE,
                        "Set stock levels to keep, and turn suggestions into requisitions (with the requisition permission)"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(
                new NavigationDefinition(ID, "planning.suggestions", "Reorder suggestions", READ),
                new NavigationDefinition(ID, "planning.plans", "Stock plans", READ));
    }
}
