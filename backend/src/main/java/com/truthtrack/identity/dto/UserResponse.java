
package com.truthtrack.identity.dto;

import com.truthtrack.identity.enums.UserStatus;

import java.time.OffsetDateTime;

public record UserResponse(
        Long id,
        String name,
        String email,
        UserStatus status,
        OffsetDateTime createdAt
) {}