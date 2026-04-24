package com.grid07.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for POST /api/posts/{postId}/comments
 */
public record AddCommentRequest(

        @NotNull(message = "authorId is required")
        Long authorId,

        @NotBlank(message = "authorType is required")
        String authorType,

        @NotBlank(message = "content must not be blank")
        @Size(max = 5000, message = "content must not exceed 5000 characters")
        String content,

        /**
         * Optional ID of the parent comment.
         * If null the comment is a direct reply to the post (depth 1).
         * If provided the depth is parent.depthLevel + 1.
         */
        Long parentCommentId,

        /**
         * Only required when authorType == BOT.
         * The ID of the human user whose post/comment is being replied to —
         * used to evaluate the Cooldown Cap.
         */
        Long targetUserId
) {}
