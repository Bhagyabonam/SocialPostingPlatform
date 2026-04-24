package com.grid07.api.service;

import com.grid07.api.dto.request.CreateBotRequest;
import com.grid07.api.dto.response.BotResponse;

public interface BotService {
    BotResponse createBot(CreateBotRequest request);
    BotResponse getBot(Long id);
}
