package com.medusa.modules.sales.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * A customer of one organization, with its contacts and delivery addresses. Refers to its
 * organization and creator by ID only, because their entities belong to core.
 */
@Entity
@Table(name = "sales_customers")
public class Customer {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private String email;
    private String phone;
    private String billingAddress;
    private String taxNumber;
    private Integer paymentTermsDays;
    private String notes;

    @Column(nullable = false)
    private boolean active;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "customer_id", nullable = false, updatable = false)
    @OrderBy("position")
    private List<CustomerContact> contacts = new ArrayList<>();

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "customer_id", nullable = false, updatable = false)
    @OrderBy("position")
    private List<CustomerAddress> addresses = new ArrayList<>();

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** Set by the service on every change, also one of contacts or addresses only. */
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    protected Customer() {
    }

    /** New customers are active. @param code already upper case */
    public Customer(UUID organizationId, UUID createdBy, String code) {
        this.organizationId = organizationId;
        this.createdBy = createdBy;
        this.code = code;
        this.active = true;
    }

    public void describe(CustomerDetails details) {
        this.name = details.name();
        this.email = details.email();
        this.phone = details.phone();
        this.billingAddress = details.billingAddress();
        this.taxNumber = details.taxNumber();
        this.paymentTermsDays = details.paymentTermsDays();
        this.notes = details.notes();
    }

    public CustomerDetails details() {
        return new CustomerDetails(name, email, phone, billingAddress, taxNumber, paymentTermsDays, notes);
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    /** The list itself, to change: entries removed from it are deleted. */
    public List<CustomerContact> contacts() {
        return contacts;
    }

    /** The list itself, to change: entries removed from it are deleted. */
    public List<CustomerAddress> addresses() {
        return addresses;
    }

    public Optional<CustomerAddress> address(UUID addressId) {
        return addresses.stream().filter(address -> address.getId().equals(addressId)).findFirst();
    }

    public Optional<CustomerAddress> defaultAddress() {
        return addresses.stream().filter(CustomerAddress::isDefaultAddress).findFirst();
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }
}
