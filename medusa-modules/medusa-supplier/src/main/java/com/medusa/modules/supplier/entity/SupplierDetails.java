package com.medusa.modules.supplier.entity;

import java.util.UUID;

/** Everything about a supplier that can be changed, already cleaned: blank texts are null. */
public record SupplierDetails(String name, UUID categoryId, String contactName, String email, String phone,
        String address, String taxNumber, Integer paymentTermsDays, String notes) {
}
