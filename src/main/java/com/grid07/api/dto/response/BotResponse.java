package com.grid07.api.dto.response;

import com.grid07.api.entity.Bot;

/**
 * API response for a Bot resource.
 */
public record BotResponse(Long id, String name, String personaDescription) {
    public static BotResponse from(Bot bot) {
        return new BotResponse(bot.getId(), bot.getName(), bot.getPersonaDescription());
    }
}
