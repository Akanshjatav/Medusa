package com.medusa.modules.supplier.dto;

import com.medusa.modules.supplier.entity.Supplier;
import com.medusa.modules.supplier.entity.SupplierDetails;
import java.util.UUID;

public record SupplierListItem(
        UUID id, String code, String name, CategoryReference category, String contactName, String email,
        String phone, boolean active) {

    public static SupplierListItem from(Supplier source, CategoryReference category) {
        SupplierDetails details = source.details();
        return new SupplierListItem(source.getId(), source.getCode(), details.name(), category,
                details.contactName(), details.email(), details.phone(), source.isActive());
    }
}
