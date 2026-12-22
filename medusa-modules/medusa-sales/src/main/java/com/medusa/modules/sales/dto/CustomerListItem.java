package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.entity.Customer;
import com.medusa.modules.sales.entity.CustomerAddress;
import java.util.UUID;

/** @param city of the default delivery address, or null */
public record CustomerListItem(UUID id, String code, String name, String email, String phone, String city,
        boolean active) {

    public static CustomerListItem from(Customer source) {
        return new CustomerListItem(source.getId(), source.getCode(), source.getName(), source.details().email(),
                source.details().phone(), source.defaultAddress().map(CustomerAddress::getCity).orElse(null),
                source.isActive());
    }
}
