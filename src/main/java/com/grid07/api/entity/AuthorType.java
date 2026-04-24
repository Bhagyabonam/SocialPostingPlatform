package com.grid07.api.entity;

/**
 * Discriminates between a human User author and an AI Bot author
 * on Post and Comment records.
 */
public enum AuthorType {
    USER,
    BOT
}
