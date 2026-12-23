package com.medusa.modules.sales.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.UUID;

/** A copy of a customer's address on an order. */
@Embeddable
public record DeliveryAddress(
        @Column(name = "address_id") UUID sourceId,
        @Column(name = "address_label") String label,
        @Column(name = "address_line1") String line1,
        @Column(name = "address_line2") String line2,
        @Column(name = "address_city") String city,
        @Column(name = "address_region") String region,
        @Column(name = "address_postal_code") String postalCode,
        @Column(name = "address_country") String country) {

    public static DeliveryAddress of(CustomerAddress address) {
        return new DeliveryAddress(address.getId(), address.getLabel(), address.getLine1(), address.getLine2(),
                address.getCity(), address.getRegion(), address.getPostalCode(), address.getCountry());
    }
}
