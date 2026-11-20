package com.shipyard.user;

import java.util.UUID;

public record LoginResponse(
        UUID userId,
        String displayName,
        String email,
        String accessToken,
        String tokenType,
        long expiresInMs
) {}