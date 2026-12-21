package com.medusa.modules.inventory.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.dto.CreateUnitRequest;
import com.medusa.modules.inventory.dto.PageResponse;
import com.medusa.modules.inventory.dto.UnitResponse;
import com.medusa.modules.inventory.dto.UpdateUnitRequest;
import com.medusa.modules.inventory.entity.UnitOfMeasure;
import com.medusa.modules.inventory.repository.UnitOfMeasureRepository;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Units of the caller's own organization. Every change is audited. */
@Service
public class UnitService {

    private final UnitOfMeasureRepository units;
    private final AuditRecorder audit;

    UnitService(UnitOfMeasureRepository units, AuditRecorder audit) {
        this.units = units;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<UnitResponse> list(AuthenticatedUser caller, int page, int size, String search, Sort sort) {
        return PageResponse.from(units.search(
                caller.organizationId(), Texts.containing(search), PageRequest.of(page, size, sort)),
                UnitResponse::from);
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_READ + "')")
    @Transactional(readOnly = true)
    public UnitResponse get(AuthenticatedUser caller, UUID id) {
        return UnitResponse.from(find(caller, id));
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_MANAGE + "')")
    @Transactional
    public UnitResponse create(AuthenticatedUser caller, CreateUnitRequest request) {
        String code = Texts.code(request.code());
        if (units.existsByOrganizationIdAndCode(caller.organizationId(), code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another unit already has this code.");
        }
        UnitOfMeasure unit = units.saveAndFlush(new UnitOfMeasure(
                caller.organizationId(), caller.id(), code, request.name().strip(), request.decimalPlaces()));
        audit.record(caller, "inventory.unit.created", target(unit),
                "code " + code + ", " + unit.getDecimalPlaces() + " decimal places");
        return UnitResponse.from(unit);
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_MANAGE + "')")
    @Transactional
    public UnitResponse update(AuthenticatedUser caller, UUID id, UpdateUnitRequest request) {
        UnitOfMeasure unit = find(caller, id);
        unit.rename(request.name().strip());
        unit = units.saveAndFlush(unit);
        audit.record(caller, "inventory.unit.updated", target(unit), null);
        return UnitResponse.from(unit);
    }

    private UnitOfMeasure find(AuthenticatedUser caller, UUID id) {
        return units.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such unit."));
    }

    private static String target(UnitOfMeasure unit) {
        return "inventory-unit:" + unit.getId();
    }
}
