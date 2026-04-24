package com.grid07.api.service.impl;

import com.grid07.api.dto.request.CreateBotRequest;
import com.grid07.api.dto.response.BotResponse;
import com.grid07.api.entity.Bot;
import com.grid07.api.exception.ResourceNotFoundException;
import com.grid07.api.repository.BotRepository;
import com.grid07.api.service.BotService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class BotServiceImpl implements BotService {

    private static final Logger log = LoggerFactory.getLogger(BotServiceImpl.class);

    private final BotRepository botRepository;

    public BotServiceImpl(BotRepository botRepository) {
        this.botRepository = botRepository;
    }

    @Override
    @Transactional
    public BotResponse createBot(CreateBotRequest request) {
        Bot bot = Bot.builder()
                .name(request.name())
                .personaDescription(request.personaDescription())
                .build();
        Bot saved = botRepository.save(bot);
        log.info("Created bot id={} name={}", saved.getId(), saved.getName());
        return BotResponse.from(saved);
    }

    @Override
    public BotResponse getBot(Long id) {
        Bot bot = botRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bot", id));
        return BotResponse.from(bot);
    }
}
