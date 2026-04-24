package com.grid07.api.exception;

/**
 * Thrown when a Redis-backed guardrail rejects a bot interaction.
 * Maps to HTTP 429 Too Many Requests.
 */
public class GuardrailException extends RuntimeException {

    private final GuardrailType guardrailType;

    public GuardrailException(GuardrailType guardrailType, String message) {
        super(message);
        this.guardrailType = guardrailType;
    }

    public GuardrailType getGuardrailType() {
        return guardrailType;
    }

    public enum GuardrailType {
        HORIZONTAL_CAP,   // > 100 bot replies on a post
        VERTICAL_CAP,     // > 20 depth levels
        COOLDOWN_CAP      // bot ↔ human cooldown active
    }
}
