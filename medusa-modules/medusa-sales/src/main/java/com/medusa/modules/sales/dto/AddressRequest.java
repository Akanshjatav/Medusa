package com.medusa.modules.sales.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * @param id an existing address to keep, or null for a new one
 * @param label such as "Head office" or "Warehouse Pune"
 * @param country ISO 3166 two-letter code, such as IN
 * @param defaultAddress the address orders deliver to unless they say otherwise; may be left out
 *     for false
 */
public record AddressRequest(
        UUID id,
        @NotBlank @Size(max = 100) String label,
        @NotBlank @Size(max = 200) String line1,
        @Size(max = 200) String line2,
        @NotBlank @Size(max = 100) String city,
        @Size(max = 100) String region,
        @Size(max = 20) String postalCode,
        @NotBlank @Pattern(regexp = "\\s*[A-Za-z]{2}\\s*") String country,
        Boolean defaultAddress) {

    public boolean isDefault() {
        return Boolean.TRUE.equals(defaultAddress);
    }
}
