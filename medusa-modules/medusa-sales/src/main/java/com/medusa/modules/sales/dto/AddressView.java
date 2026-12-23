package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.entity.DeliveryAddress;

/** A delivery address as copied onto an order. */
public record AddressView(String label, String line1, String line2, String city, String region, String postalCode,
        String country) {

    public static AddressView of(DeliveryAddress address) {
        return address == null ? null : new AddressView(address.label(), address.line1(), address.line2(),
                address.city(), address.region(), address.postalCode(), address.country());
    }
}
