package com.medusa.modules.supplier;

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
 * Inventory, because suppliers name the products they sell (decision 35).
 */
@Component
public class SupplierModule implements PlatformModule {

    public static final String ID = "medusa-supplier";

    public static final String SUPPLIER_READ = "supplier.supplier.read";
    public static final String SUPPLIER_MANAGE = "supplier.supplier.manage";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(ID, "Suppliers", "Suppliers, their categories and the products they sell.",
                "1.0.0", PlatformContract.VERSION);
    }

    @Override
    public List<ModuleDependency> dependencies() {
        return List.of(new ModuleDependency("medusa-inventory", "1.0.0"));
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(SUPPLIER_READ, "View suppliers, supplier categories and what suppliers sell"),
                new PermissionDefinition(SUPPLIER_MANAGE,
                        "Create and change suppliers, supplier categories and what suppliers sell"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(
                new NavigationDefinition(ID, "supplier.suppliers", "Suppliers", SUPPLIER_READ),
                new NavigationDefinition(ID, "supplier.categories", "Supplier categories", SUPPLIER_READ));
    }
}
