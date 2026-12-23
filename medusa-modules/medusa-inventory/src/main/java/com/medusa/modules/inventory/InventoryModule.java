package com.medusa.modules.inventory;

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
 * Warehouse, because products name warehouses that only Warehouse can check (decision 25).
 */
@Component
public class InventoryModule implements PlatformModule {

    public static final String ID = "medusa-inventory";

    public static final String CATALOG_READ = "inventory.catalog.read";
    public static final String CATALOG_MANAGE = "inventory.catalog.manage";
    public static final String STOCK_READ = "inventory.stock.read";
    public static final String STOCK_RECEIVE = "inventory.stock.receive";
    public static final String STOCK_ISSUE = "inventory.stock.issue";
    public static final String STOCK_ADJUST = "inventory.stock.adjust";
    public static final String STOCK_REVERSE = "inventory.stock.reverse";
    public static final String STOCK_REPAIR = "inventory.stock.repair";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(
                ID, "Inventory", "Products, units of measure and stock.", "1.0.0", PlatformContract.VERSION);
    }

    @Override
    public List<ModuleDependency> dependencies() {
        return List.of(new ModuleDependency("medusa-warehouse", "1.0.0"));
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(CATALOG_READ, "View products, categories and units of measure"),
                new PermissionDefinition(CATALOG_MANAGE, "Create and change products, categories and units of measure"),
                new PermissionDefinition(STOCK_READ, "View stock levels, stock movements and stock documents"),
                new PermissionDefinition(STOCK_RECEIVE, "Receive stock"),
                new PermissionDefinition(STOCK_ISSUE, "Issue stock"),
                new PermissionDefinition(STOCK_ADJUST, "Adjust stock"),
                new PermissionDefinition(STOCK_REVERSE, "Reverse posted stock documents"),
                new PermissionDefinition(STOCK_REPAIR, "Repair stock totals that differ from the movements"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(
                new NavigationDefinition(ID, "inventory.products", "Products", CATALOG_READ),
                new NavigationDefinition(ID, "inventory.categories", "Categories", CATALOG_READ),
                new NavigationDefinition(ID, "inventory.units", "Units of measure", CATALOG_READ),
                new NavigationDefinition(ID, "inventory.stock", "Stock", STOCK_READ),
                new NavigationDefinition(ID, "inventory.stock-documents", "Stock documents", STOCK_READ),
                new NavigationDefinition(ID, "inventory.movements", "Movements", STOCK_READ),
                new NavigationDefinition(ID, "inventory.stock-check", "Stock check", STOCK_READ));
    }
}
