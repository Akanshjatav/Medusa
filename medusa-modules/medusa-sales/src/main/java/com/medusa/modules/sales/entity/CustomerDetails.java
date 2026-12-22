package com.medusa.modules.sales.entity;

/** Everything about a customer that can be changed, already cleaned: blank texts are null. */
public record CustomerDetails(String name, String email, String phone, String billingAddress, String taxNumber,
        Integer paymentTermsDays, String notes) {
}
