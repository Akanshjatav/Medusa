package com.medusa.core.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import org.hibernate.annotations.UpdateTimestamp;

/** A core entity that can change after it is created. */
@MappedSuperclass
public abstract class UpdatableEntity extends BaseEntity {

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
