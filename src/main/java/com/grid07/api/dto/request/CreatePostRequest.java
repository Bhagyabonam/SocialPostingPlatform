package com.grid07.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for POST /api/posts
 */
public record CreatePostRequest(

        @NotNull(message = "authorId is required")
        Long authorId,

        /**
         * "USER" or "BOT"
         */
        @NotBlank(message = "authorType is required")
        String authorType,

        @NotBlank(message = "content must not be blank")
        @Size(max = 5000, message = "content must not exceed 5000 characters")
        String content
) {}
