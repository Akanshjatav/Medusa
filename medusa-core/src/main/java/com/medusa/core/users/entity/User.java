package com.medusa.core.users.entity;

import com.medusa.core.common.persistence.UpdatableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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

    @Column(nullable = false)
    private int failedLogins;

    @Column(nullable = false)
    private int lockCount;

    private Instant lockedUntil;

    @Column(nullable = false)
    private Instant passwordChangedAt;

    @Column(nullable = false)
    private boolean mustChangePassword;

    protected User() {
    }

    public User(String username, String email, String passwordHash) {
        this.username = normalize(username);
        this.email = normalize(email);
        this.passwordHash = passwordHash;
        this.active = true;
        this.passwordChangedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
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

    /**
     * Sets a new password. Tokens issued before this second are refused from then on (decision 56);
     * token times have whole seconds, so a token issued later in the same second still works.
     *
     * @param temporary true when an administrator set it: the user must choose their own next
     */
    public void changePassword(String passwordHash, boolean temporary, Instant now) {
        this.passwordHash = passwordHash;
        this.passwordChangedAt = now.truncatedTo(ChronoUnit.SECONDS);
        this.mustChangePassword = temporary;
        unlock();
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /**
     * Counts a wrong password. The fifth in a row locks the account: 15 minutes, doubling with each
     * lock until a successful login, at most 24 hours.
     *
     * @return true when this failure locked the account
     */
    public boolean failedLogin(Instant now, int limit, Duration firstLock, Duration longestLock) {
        failedLogins++;
        if (failedLogins < limit) {
            return false;
        }
        failedLogins = 0;
        lockCount++;
        Duration lock = firstLock.multipliedBy(1L << Math.min(lockCount - 1, 20));
        lockedUntil = now.plus(lock.compareTo(longestLock) > 0 ? longestLock : lock);
        return true;
    }

    public void unlock() {
        failedLogins = 0;
        lockCount = 0;
        lockedUntil = null;
    }

    public int getFailedLogins() {
        return failedLogins;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Instant getPasswordChangedAt() {
        return passwordChangedAt;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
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
