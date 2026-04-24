package com.grid07.api.dto.response;

import com.grid07.api.entity.User;

/**
 * API response for a User resource.
 */
public record UserResponse(Long id, String username, boolean isPremium) {
    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.isPremium());
    }
}
