package com.grid07.api.controller;

import com.grid07.api.dto.request.CreateBotRequest;
import com.grid07.api.dto.response.BotResponse;
import com.grid07.api.service.BotService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for Bot resource management.
 *
 * POST /api/bots        → register a bot
 * GET  /api/bots/{id}   → get a bot
 */
@RestController
@RequestMapping("/api/bots")
public class BotController {

    private final BotService botService;

    public BotController(BotService botService) {
        this.botService = botService;
    }

    /**
     * POST /api/bots
     *
     * {
     *   "name":               "Alpha Bot",
     *   "personaDescription": "A helpful assistant bot."
     * }
     */
    @PostMapping
    public ResponseEntity<BotResponse> createBot(
            @Valid @RequestBody CreateBotRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(botService.createBot(request));
    }

    /**
     * GET /api/bots/{id}
     */
    @GetMapping("/{id}")
    public ResponseEntity<BotResponse> getBot(@PathVariable Long id) {
        return ResponseEntity.ok(botService.getBot(id));
    }
}
