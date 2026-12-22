package com.medusa.modules.supplier.dto;

import com.medusa.modules.supplier.entity.Supplier;
import com.medusa.modules.supplier.entity.SupplierDetails;
import java.time.Instant;
import java.util.UUID;

/**
 * Optional fields are null when empty.
 *
 * @param productCount how many products the supplier sells
 */
public record SupplierResponse(
        UUID id,
        String code,
        String name,
        CategoryReference category,
        String contactName,
        String email,
        String phone,
        String address,
        String taxNumber,
        Integer paymentTermsDays,
        String notes,
        boolean active,
        long productCount,
        Instant createdAt,
        Instant updatedAt,
        UUID createdBy) {

    public static SupplierResponse from(Supplier source, CategoryReference category, long productCount) {
        SupplierDetails details = source.details();
        return new SupplierResponse(source.getId(), source.getCode(), details.name(), category,
                details.contactName(), details.email(), details.phone(), details.address(), details.taxNumber(),
                details.paymentTermsDays(), details.notes(), source.isActive(), productCount, source.getCreatedAt(),
                source.getUpdatedAt(), source.getCreatedBy());
    }
}
