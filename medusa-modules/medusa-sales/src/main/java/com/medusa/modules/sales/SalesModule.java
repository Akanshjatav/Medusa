package com.medusa.modules.sales;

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
 * Inventory and Warehouse, because orders reserve and dispatch stock (decision 38).
 */
@Component
public class SalesModule implements PlatformModule {

    public static final String ID = "medusa-sales";

    public static final String CUSTOMER_READ = "sales.customer.read";
    public static final String CUSTOMER_MANAGE = "sales.customer.manage";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(ID, "Sales", "Customers, sales orders, dispatches and customer returns.",
                "1.0.0", PlatformContract.VERSION);
    }

    @Override
    public List<ModuleDependency> dependencies() {
        return List.of(new ModuleDependency("medusa-inventory"), new ModuleDependency("medusa-warehouse"));
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(CUSTOMER_READ, "View customers, their contacts and delivery addresses"),
                new PermissionDefinition(CUSTOMER_MANAGE,
                        "Create and change customers, their contacts and delivery addresses"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(new NavigationDefinition(ID, "sales.customers", "Customers", CUSTOMER_READ));
    }
}
