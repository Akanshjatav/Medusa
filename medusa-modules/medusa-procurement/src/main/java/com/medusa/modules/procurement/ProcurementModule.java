package com.medusa.modules.procurement;

import com.medusa.contracts.module.ConfigurationConstraints;
import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ConfigurationScope;
import com.medusa.contracts.module.ConfigurationType;
import com.medusa.contracts.module.ModuleDependency;
import com.medusa.contracts.module.ModuleDescriptor;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.module.PlatformModule;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Requisitions, purchase orders and, from Step 4, goods receipts (decisions 35 and 36). */
@Component
public class ProcurementModule implements PlatformModule {

    public static final String ID = "medusa-procurement";

    public static final String READ = "procurement.order.read";
    public static final String REQUEST = "procurement.requisition.manage";
    public static final String MANAGE = "procurement.order.manage";
    public static final String APPROVE = "procurement.order.approve";
    public static final String RECEIVE = "procurement.receipt.post";

    /** The currency of a new purchase order when its author names none. */
    public static final String DEFAULT_CURRENCY = "procurement.orders.defaultCurrency";

    /** How much more than ordered may be received, in percent of the ordered quantity. */
    public static final String OVER_RECEIPT_PERCENT = "procurement.receipts.overReceiptPercent";

    @Override
    public ModuleDescriptor descriptor() {
        return new ModuleDescriptor(ID, "Procurement", "Purchase requisitions, purchase orders and goods receipts.", "1.0.0",
                PlatformContract.VERSION);
    }

    @Override
    public List<ModuleDependency> dependencies() {
        return List.of(new ModuleDependency("medusa-supplier", "1.0.0"), new ModuleDependency("medusa-inventory", "1.0.0"),
                new ModuleDependency("medusa-warehouse", "1.0.0"));
    }

    @Override
    public List<PermissionDefinition> permissions() {
        return List.of(
                new PermissionDefinition(READ, "View purchase requisitions and purchase orders"),
                new PermissionDefinition(REQUEST, "Create, change and submit purchase requisitions"),
                new PermissionDefinition(MANAGE, "Create, change, submit, send, close and cancel purchase orders"),
                new PermissionDefinition(APPROVE, "Approve or reject purchase requisitions and purchase orders"),
                new PermissionDefinition(RECEIVE, "Record and post goods receipts, which add stock"));
    }

    @Override
    public List<NavigationDefinition> navigation() {
        return List.of(
                new NavigationDefinition(ID, "procurement.requisitions", "Purchase requisitions", READ),
                new NavigationDefinition(ID, "procurement.orders", "Purchase orders", READ),
                new NavigationDefinition(ID, "procurement.receipts", "Goods receipts", READ));
    }

    @Override
    public List<ConfigurationDefinition> configurations() {
        return List.of(
                new ConfigurationDefinition(DEFAULT_CURRENCY,
                        "Currency of new purchase orders, as a three-letter ISO 4217 code such as INR or EUR",
                        ConfigurationType.STRING, "INR", true,
                        Set.of(ConfigurationScope.PLATFORM, ConfigurationScope.ORGANIZATION),
                        ConfigurationConstraints.maxLength(3)),
                new ConfigurationDefinition(OVER_RECEIPT_PERCENT,
                        "How much more than ordered may be received, in percent of the ordered quantity",
                        ConfigurationType.INTEGER, "0", true,
                        Set.of(ConfigurationScope.PLATFORM, ConfigurationScope.ORGANIZATION),
                        ConfigurationConstraints.range(0, 100)));
    }
}
