package com.grid07.api.dto.response;

import com.grid07.api.entity.AuthorType;
import com.grid07.api.entity.Post;

import java.time.LocalDateTime;

/**
 * API response for a Post resource.
 */
public record PostResponse(
        Long id,
        Long authorId,
        AuthorType authorType,
        String content,
        LocalDateTime createdAt,
        Long viralityScore,
        Long likeCount
) {
    public static PostResponse from(Post post, Long viralityScore, Long likeCount) {
        return new PostResponse(
                post.getId(),
                post.getAuthorId(),
                post.getAuthorType(),
                post.getContent(),
                post.getCreatedAt(),
                viralityScore,
                likeCount
        );
    }
}
