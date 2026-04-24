package com.grid07.api.dto.request;

import jakarta.validation.constraints.NotNull;

/**
 * Request body for POST /api/posts/{postId}/like
 */
public record LikePostRequest(

        @NotNull(message = "userId is required")
        Long userId
) {}
