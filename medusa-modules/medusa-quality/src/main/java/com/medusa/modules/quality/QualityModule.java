package com.medusa.modules.quality;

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
 * Inventory and Warehouse, because inspected goods are held in stock (decision 45). Sales and
 * Procurement are not needed: without them, no returns or receipts arrive.
 */
@Component
public class QualityModule implements PlatformModule {

    public static final String ID = "medusa-quality";

    public static final String INSPECTION_READ = "quality.inspection.read";
    public static final String INSPECTION_DECIDE = "quality.inspection.decide";
    public static final String RULE_MANAGE = "quality.rule.manage";
    public static final String RECALL_MANAGE = "quality.recall.manage";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(ID, "Quality",
                "Inspections of returned and received goods, and recalls of products.",
                "1.0.0", PlatformContract.VERSION);
    }

    @Override
    public List<ModuleDependency> dependencies() {
        return List.of(new ModuleDependency("medusa-inventory", "1.0.0"), new ModuleDependency("medusa-warehouse", "1.0.0"));
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(INSPECTION_READ, "View inspections, inspection rules and recalls"),
                new PermissionDefinition(INSPECTION_DECIDE,
                        "Decide on inspected goods: release them to stock, scrap them or block them"),
                new PermissionDefinition(RULE_MANAGE, "Choose which products are inspected when they are received"),
                new PermissionDefinition(RECALL_MANAGE,
                        "Open recalls, which block a product's stock, and close them by releasing or scrapping it"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(
                new NavigationDefinition(ID, "quality.inspections", "Inspections", INSPECTION_READ),
                new NavigationDefinition(ID, "quality.rules", "Inspected on receipt", INSPECTION_READ),
                new NavigationDefinition(ID, "quality.recalls", "Recalls", INSPECTION_READ));
    }
}
