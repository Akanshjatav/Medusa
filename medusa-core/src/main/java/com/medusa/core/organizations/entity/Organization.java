package com.medusa.core.organizations.entity;

import com.medusa.core.common.persistence.UpdatableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.ZoneId;
import java.util.Locale;

/** A unit inside the client that owns this instance. */
@Entity
@Table(name = "organizations")
public class Organization extends UpdatableEntity {

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private boolean active;

    /** An IANA time zone ID, checked when set. */
    @Column(nullable = false)
    private String timeZone;

    protected Organization() {
    }

    /** An organization working in UTC. */
    public Organization(String code, String name) {
        this(code, name, ZoneId.of("UTC"));
    }

    public Organization(String code, String name, ZoneId timeZone) {
        this.code = code.strip().toLowerCase(Locale.ROOT);
        this.name = name.strip();
        this.active = true;
        this.timeZone = timeZone.getId();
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

    public ZoneId getTimeZone() {
        return ZoneId.of(timeZone);
    }
}
