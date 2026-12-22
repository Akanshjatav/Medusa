package com.medusa.modules.sales.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** A person to talk to at a customer. At most one is the primary contact. */
@Entity
@Table(name = "sales_customer_contacts")
public class CustomerContact {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false)
    private String name;

    private String role;
    private String email;
    private String phone;

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    protected CustomerContact() {
    }

    public CustomerContact(UUID organizationId) {
        this.organizationId = organizationId;
    }

    /** Texts already cleaned. */
    public void describe(int position, String name, String role, String email, String phone, boolean primary) {
        this.position = position;
        this.name = name;
        this.role = role;
        this.email = email;
        this.phone = phone;
        this.primary = primary;
    }

    public UUID getId() {
        return id;
    }

    public int getPosition() {
        return position;
    }

    public String getName() {
        return name;
    }

    public String getRole() {
        return role;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public boolean isPrimary() {
        return primary;
    }
}
