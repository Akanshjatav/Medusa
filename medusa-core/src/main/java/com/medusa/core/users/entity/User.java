package com.medusa.core.users.entity;

import com.medusa.core.common.persistence.UpdatableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Locale;

/** Usernames and emails are stored in lowercase, so they are unique regardless of case. */
@Entity
@Table(name = "users")
public class User extends UpdatableEntity {

    @Column(nullable = false)
    private String username;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private boolean active;

    protected User() {
    }

    public User(String username, String email, String passwordHash) {
        this.username = normalize(username);
        this.email = normalize(email);
        this.passwordHash = passwordHash;
        this.active = true;
    }

    /** Form in which usernames and emails are stored. Apply it before looking one up. */
    public static String normalize(String usernameOrEmail) {
        return usernameOrEmail.strip().toLowerCase(Locale.ROOT);
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean isActive() {
        return active;
    }
}
