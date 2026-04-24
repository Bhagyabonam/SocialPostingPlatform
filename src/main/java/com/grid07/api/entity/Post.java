package com.grid07.api.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * A post that can be authored by a User or a Bot.
 * The author_id column stores the ID of whichever entity authored it;
 * author_type discriminates between the two.
 *
 * Assumption: We store author_id + author_type as a polymorphic reference
 * (rather than two nullable FK columns) to keep the schema simple and avoid
 * nullable foreign-key pairs. The application layer resolves the actual
 * author via the appropriate repository.
 */
@Entity
@Table(name = "posts", indexes = {
        @Index(name = "idx_posts_author", columnList = "author_id, author_type"),
        @Index(name = "idx_posts_created_at", columnList = "created_at")
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Post {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * ID of the User or Bot that wrote this post.
     */
    @Column(name = "author_id", nullable = false)
    private Long authorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "author_type", nullable = false, length = 10)
    private AuthorType authorType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
