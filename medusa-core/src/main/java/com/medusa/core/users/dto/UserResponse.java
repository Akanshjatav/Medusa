package com.medusa.core.users.dto;

import com.medusa.core.users.entity.User;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String username,
        String email,
        boolean active,
        List<String> roles,
        Instant createdAt,
        Instant updatedAt) {

    public static UserResponse from(User user, List<String> roles) {
        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.isActive(),
                roles,
                user.getCreatedAt(),
                user.getUpdatedAt());
    }
}
