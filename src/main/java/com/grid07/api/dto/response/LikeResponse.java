package com.grid07.api.dto.response;

/**
 * API response for a like action.
 */
public record LikeResponse(
        Long postId,
        Long userId,
        Long totalLikes,
        Long viralityScore
) {}
