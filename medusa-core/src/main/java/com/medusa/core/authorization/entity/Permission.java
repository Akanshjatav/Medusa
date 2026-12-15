package com.medusa.core.authorization.entity;

import com.medusa.core.common.persistence.UpdatableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "permissions")
public class Permission extends UpdatableEntity {

    @Column(name = "permission_key", nullable = false, updatable = false)
    private String key;

    @Column(nullable = false)
    private String description;

    protected Permission() {
    }

    public Permission(String key, String description) {
        this.key = key;
        this.description = description;
    }

    public void describe(String description) {
        this.description = description;
    }

    public String getKey() {
        return key;
    }

    public String getDescription() {
        return description;
    }
}
