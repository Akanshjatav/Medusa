package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.entity.CustomerAddress;
import java.util.UUID;

public record AddressResponse(UUID id, String label, String line1, String line2, String city, String region,
        String postalCode, String country, boolean defaultAddress) {

    public static AddressResponse from(CustomerAddress source) {
        return new AddressResponse(source.getId(), source.getLabel(), source.getLine1(), source.getLine2(),
                source.getCity(), source.getRegion(), source.getPostalCode(), source.getCountry(),
                source.isDefaultAddress());
    }
}
