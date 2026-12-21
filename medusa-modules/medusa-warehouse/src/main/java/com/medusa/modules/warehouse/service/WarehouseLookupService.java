package com.medusa.modules.warehouse.service;

import com.medusa.modules.warehouse.api.WarehouseLookup;
import com.medusa.modules.warehouse.api.WarehouseNotUsableException;
import com.medusa.modules.warehouse.api.WarehouseNotUsableException.Reason;
import com.medusa.modules.warehouse.api.WarehouseSummary;
import com.medusa.modules.warehouse.entity.Warehouse;
import com.medusa.modules.warehouse.repository.WarehouseRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What other modules use. It checks no permissions: the calling module has already checked its
 * own. It works whether this module is active or not, because the data stays valid either way;
 * a consumer cannot be activated without this module being active (its declared dependency).
 */
@Service
public class WarehouseLookupService implements WarehouseLookup {

    private final WarehouseRepository warehouses;

    WarehouseLookupService(WarehouseRepository warehouses) {
        this.warehouses = warehouses;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WarehouseSummary> find(UUID organizationId, UUID warehouseId) {
        if (organizationId == null || warehouseId == null) {
            return Optional.empty();
        }
        return warehouses.findByIdAndOrganizationId(warehouseId, organizationId).map(Warehouse::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public WarehouseSummary requireActive(UUID organizationId, UUID warehouseId) {
        WarehouseSummary warehouse = find(organizationId, warehouseId)
                .orElseThrow(() -> new WarehouseNotUsableException(warehouseId, Reason.NOT_FOUND));
        if (!warehouse.active()) {
            throw new WarehouseNotUsableException(warehouseId, Reason.INACTIVE);
        }
        return warehouse;
    }
}
