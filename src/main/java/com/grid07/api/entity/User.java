package com.grid07.api.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * Represents a human user of the platform.
 */
@Entity
@Table(name = "users",
       uniqueConstraints = @UniqueConstraint(name = "uk_users_username", columnNames = "username"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String username;

    /**
     * Premium users receive enhanced features (e.g., higher virality visibility).
     */
    @Column(name = "is_premium", nullable = false)
    @Builder.Default
    private boolean isPremium = false;
}
