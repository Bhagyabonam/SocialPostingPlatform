package com.grid07.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for POST /api/bots
 */
public record CreateBotRequest(

        @NotBlank(message = "name is required")
        @Size(max = 100, message = "name must not exceed 100 characters")
        String name,

        @Size(max = 2000, message = "personaDescription must not exceed 2000 characters")
        String personaDescription
) {}
