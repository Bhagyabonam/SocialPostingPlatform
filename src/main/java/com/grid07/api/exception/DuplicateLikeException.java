package com.grid07.api.exception;

/**
 * Thrown when a user attempts to like a post they have already liked.
 * Maps to HTTP 409 Conflict.
 */
public class DuplicateLikeException extends RuntimeException {
    public DuplicateLikeException(Long postId, Long userId) {
        super("User " + userId + " has already liked post " + postId);
    }
}
