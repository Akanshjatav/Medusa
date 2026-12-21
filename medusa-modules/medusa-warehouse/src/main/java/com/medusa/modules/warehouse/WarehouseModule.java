package com.medusa.modules.warehouse;

import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.List;
import org.springframework.stereotype.Component;

/** Tells the platform what this module is and what it adds. All keys are permanent. */
@Component
public class WarehouseModule implements PlatformModule {

    public static final String ID = "medusa-warehouse";

    public static final String WAREHOUSE_READ = "warehouse.warehouse.read";
    public static final String WAREHOUSE_MANAGE = "warehouse.warehouse.manage";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(
                ID, "Warehouse", "The warehouses of each organization.", "1.0.0", PlatformContract.VERSION);
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(WAREHOUSE_READ, "View warehouses"),
                new PermissionDefinition(WAREHOUSE_MANAGE, "Create, change, activate and deactivate warehouses"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(new NavigationDefinition(ID, "warehouse.warehouses", "Warehouses", WAREHOUSE_READ));
    }
}
