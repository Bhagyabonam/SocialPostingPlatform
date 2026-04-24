package com.grid07.api.controller;

import com.grid07.api.dto.request.AddCommentRequest;
import com.grid07.api.dto.request.CreatePostRequest;
import com.grid07.api.dto.request.LikePostRequest;
import com.grid07.api.dto.response.CommentResponse;
import com.grid07.api.dto.response.LikeResponse;
import com.grid07.api.dto.response.PostResponse;
import com.grid07.api.service.PostService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for the three core endpoints specified in Phase 1, plus a
 * convenience GET /api/posts/{postId} for testing.
 *
 * POST /api/posts                        → create a post
 * POST /api/posts/{postId}/comments      → add a comment (with guardrails for bots)
 * POST /api/posts/{postId}/like          → like a post (human only)
 * GET  /api/posts/{postId}               → retrieve a post with its live virality score
 */
@RestController
@RequestMapping("/api/posts")
public class PostController {

    private final PostService postService;

    public PostController(PostService postService) {
        this.postService = postService;
    }

    // ── Create Post ──────────────────────────────────────────────────────────

    /**
     * POST /api/posts
     *
     * Request body:
     * {
     *   "authorId":   1,
     *   "authorType": "USER",   // or "BOT"
     *   "content":    "Hello world!"
     * }
     */
    @PostMapping
    public ResponseEntity<PostResponse> createPost(
            @Valid @RequestBody CreatePostRequest request) {

        PostResponse response = postService.createPost(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // ── Add Comment ──────────────────────────────────────────────────────────

    /**
     * POST /api/posts/{postId}/comments
     *
     * Request body (USER):
     * {
     *   "authorId":   2,
     *   "authorType": "USER",
     *   "content":    "Nice post!"
     * }
     *
     * Request body (BOT):
     * {
     *   "authorId":      1,
     *   "authorType":    "BOT",
     *   "content":       "Thanks for sharing!",
     *   "targetUserId":  2,          // required for bots — the human being replied to
     *   "parentCommentId": null      // optional; omit for top-level reply
     * }
     *
     * Error responses:
     *   429 – HORIZONTAL_CAP  (> 100 bot replies on this post)
     *   429 – VERTICAL_CAP    (> 20 depth levels)
     *   429 – COOLDOWN_CAP    (bot ↔ human cooldown active)
     */
    @PostMapping("/{postId}/comments")
    public ResponseEntity<CommentResponse> addComment(
            @PathVariable Long postId,
            @Valid @RequestBody AddCommentRequest request) {

        CommentResponse response = postService.addComment(postId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // ── Like Post ────────────────────────────────────────────────────────────

    /**
     * POST /api/posts/{postId}/like
     *
     * Request body:
     * {
     *   "userId": 2
     * }
     *
     * Error responses:
     *   409 – user has already liked this post
     */
    @PostMapping("/{postId}/like")
    public ResponseEntity<LikeResponse> likePost(
            @PathVariable Long postId,
            @Valid @RequestBody LikePostRequest request) {

        LikeResponse response = postService.likePost(postId, request);
        return ResponseEntity.ok(response);
    }

    // ── Get Post ─────────────────────────────────────────────────────────────

    /**
     * GET /api/posts/{postId}
     * Returns the post along with its live Redis virality score and like count.
     */
    @GetMapping("/{postId}")
    public ResponseEntity<PostResponse> getPost(@PathVariable Long postId) {
        return ResponseEntity.ok(postService.getPost(postId));
    }
}
