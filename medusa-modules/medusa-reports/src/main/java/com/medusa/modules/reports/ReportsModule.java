package com.medusa.modules.reports;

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
 * Inventory and Warehouse; the purchase and sales reports also need Procurement and Sales, and are
 * refused while those are off (decision 60).
 */
@Component
public class ReportsModule implements PlatformModule {

    public static final String ID = "medusa-reports";

    public static final String STOCK = "reports.stock.read";
    public static final String PURCHASES = "reports.purchase.read";
    public static final String SALES = "reports.sales.read";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(ID, "Reports",
                "Stock on hand and its value, stock movements, purchase spend and sales quantities, with CSV export.",
                "1.0.0", PlatformContract.VERSION);
    }

    @Override
    public List<ModuleDependency> dependencies() {
        return List.of(new ModuleDependency("medusa-inventory", "1.0.0"), new ModuleDependency("medusa-warehouse", "1.0.0"));
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(STOCK, "View stock on hand, its value and stock movements in reports"),
                new PermissionDefinition(PURCHASES, "View what was spent with each supplier in reports"),
                new PermissionDefinition(SALES, "View sales quantities by customer and product in reports"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(
                new NavigationDefinition(ID, "reports.stock", "Stock on hand", STOCK),
                new NavigationDefinition(ID, "reports.movements", "Stock movements", STOCK),
                new NavigationDefinition(ID, "reports.purchases", "Purchase spend", PURCHASES),
                new NavigationDefinition(ID, "reports.sales", "Sales quantities", SALES));
    }
}
