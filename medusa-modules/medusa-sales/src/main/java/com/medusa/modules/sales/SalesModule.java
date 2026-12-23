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
    public static final String ORDER_READ = "sales.order.read";
    public static final String ORDER_MANAGE = "sales.order.manage";
    public static final String DISPATCH = "sales.dispatch.manage";
    public static final String RETURN = "sales.return.manage";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(ID, "Sales", "Customers, sales orders, dispatches and customer returns.",
                "1.0.0", PlatformContract.VERSION);
    }

    @Override
    public List<ModuleDependency> dependencies() {
        return List.of(new ModuleDependency("medusa-inventory", "1.0.0"), new ModuleDependency("medusa-warehouse", "1.0.0"));
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(CUSTOMER_READ, "View customers, their contacts and delivery addresses"),
                new PermissionDefinition(CUSTOMER_MANAGE,
                        "Create and change customers, their contacts and delivery addresses"),
                new PermissionDefinition(ORDER_READ, "View sales orders and the stock available for them"),
                new PermissionDefinition(ORDER_MANAGE,
                        "Create, change, confirm, cancel and close sales orders; confirming reserves stock"),
                new PermissionDefinition(DISPATCH, "Create and post dispatches; posting issues the reserved stock"),
                new PermissionDefinition(RETURN,
                        "Create and post customer returns; posting receives the goods back into stock"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(
                new NavigationDefinition(ID, "sales.orders", "Sales orders", ORDER_READ),
                new NavigationDefinition(ID, "sales.dispatches", "Dispatches", ORDER_READ),
                new NavigationDefinition(ID, "sales.returns", "Customer returns", ORDER_READ),
                new NavigationDefinition(ID, "sales.customers", "Customers", CUSTOMER_READ));
    }
}
