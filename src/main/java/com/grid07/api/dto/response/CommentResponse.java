package com.grid07.api.dto.response;

import com.grid07.api.entity.AuthorType;
import com.grid07.api.entity.Comment;

import java.time.LocalDateTime;

/**
 * API response for a Comment resource.
 */
public record CommentResponse(
        Long id,
        Long postId,
        Long parentCommentId,
        Long authorId,
        AuthorType authorType,
        String content,
        int depthLevel,
        LocalDateTime createdAt
) {
    public static CommentResponse from(Comment comment) {
        return new CommentResponse(
                comment.getId(),
                comment.getPost().getId(),
                comment.getParentComment() != null ? comment.getParentComment().getId() : null,
                comment.getAuthorId(),
                comment.getAuthorType(),
                comment.getContent(),
                comment.getDepthLevel(),
                comment.getCreatedAt()
        );
    }
}
