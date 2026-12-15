package com.medusa.core.users.entity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class UserTest {

    @Test
    void storesUsernameAndEmailInLowercaseWithoutSurroundingSpaces() {
        User user = new User("  Akira ", "Akira@Example.COM", "hash");

        assertThat(user.getUsername()).isEqualTo("akira");
        assertThat(user.getEmail()).isEqualTo("akira@example.com");
        assertThat(user.isActive()).isTrue();
    }
}
