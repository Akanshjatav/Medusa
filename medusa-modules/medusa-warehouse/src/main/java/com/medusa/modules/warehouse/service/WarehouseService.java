package com.medusa.modules.warehouse.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.warehouse.WarehouseModule;
import com.medusa.modules.warehouse.dto.CreateWarehouseRequest;
import com.medusa.modules.warehouse.dto.UpdateWarehouseRequest;
import com.medusa.modules.warehouse.dto.WarehousePageResponse;
import com.medusa.modules.warehouse.dto.WarehouseResponse;
import com.medusa.modules.warehouse.entity.Warehouse;
import com.medusa.modules.warehouse.repository.WarehouseRepository;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Works only with the warehouses of the caller's own organization. Every change is audited. */
@Service
public class WarehouseService {

    private final WarehouseRepository warehouses;
    private final AuditRecorder audit;

    WarehouseService(WarehouseRepository warehouses, AuditRecorder audit) {
        this.warehouses = warehouses;
        this.audit = audit;
    }

    /** @param active null for all warehouses */
    @PreAuthorize("hasAuthority('" + WarehouseModule.WAREHOUSE_READ + "')")
    @Transactional(readOnly = true)
    public WarehousePageResponse list(
            AuthenticatedUser caller, int page, int size, String search, Boolean active, Sort sort) {
        return WarehousePageResponse.from(warehouses.search(
                caller.organizationId(), active, containing(search), PageRequest.of(page, size, sort)));
    }

    /** A warehouse of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + WarehouseModule.WAREHOUSE_READ + "')")
    @Transactional(readOnly = true)
    public WarehouseResponse get(AuthenticatedUser caller, UUID id) {
        return WarehouseResponse.from(find(caller, id));
    }

    @PreAuthorize("hasAuthority('" + WarehouseModule.WAREHOUSE_MANAGE + "')")
    @Transactional
    public WarehouseResponse create(AuthenticatedUser caller, CreateWarehouseRequest request) {
        String code = request.code().strip().toUpperCase(Locale.ROOT);
        if (warehouses.existsByOrganizationIdAndCode(caller.organizationId(), code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another warehouse already has this code.");
        }
        Warehouse warehouse = warehouses.saveAndFlush(new Warehouse(
                caller.organizationId(), caller.id(), code, request.name().strip(), clean(request.description())));
        audit.record(caller, "warehouse.created", target(warehouse), "code " + code);
        return WarehouseResponse.from(warehouse);
    }

    @PreAuthorize("hasAuthority('" + WarehouseModule.WAREHOUSE_MANAGE + "')")
    @Transactional
    public WarehouseResponse update(AuthenticatedUser caller, UUID id, UpdateWarehouseRequest request) {
        Warehouse warehouse = find(caller, id);
        warehouse.rename(request.name().strip(), clean(request.description()));
        warehouse = warehouses.saveAndFlush(warehouse);
        audit.record(caller, "warehouse.updated", target(warehouse), null);
        return WarehouseResponse.from(warehouse);
    }

    /** Changing to the state it already has does nothing and records nothing. */
    @PreAuthorize("hasAuthority('" + WarehouseModule.WAREHOUSE_MANAGE + "')")
    @Transactional
    public WarehouseResponse setActive(AuthenticatedUser caller, UUID id, boolean active) {
        Warehouse warehouse = find(caller, id);
        if (warehouse.isActive() != active) {
            warehouse.setActive(active);
            warehouse = warehouses.saveAndFlush(warehouse);
            audit.record(caller, active ? "warehouse.activated" : "warehouse.deactivated", target(warehouse), null);
        }
        return WarehouseResponse.from(warehouse);
    }

    private Warehouse find(AuthenticatedUser caller, UUID id) {
        return warehouses.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such warehouse."));
    }

    private static String target(Warehouse warehouse) {
        return "warehouse:" + warehouse.getId();
    }

    private static String clean(String description) {
        return description == null || description.isBlank() ? null : description.strip();
    }

    private static String containing(String search) {
        String escaped = search.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
