package com.grid07.api.service.impl;

import com.grid07.api.dto.request.AddCommentRequest;
import com.grid07.api.dto.request.CreatePostRequest;
import com.grid07.api.dto.request.LikePostRequest;
import com.grid07.api.dto.response.CommentResponse;
import com.grid07.api.dto.response.LikeResponse;
import com.grid07.api.dto.response.PostResponse;
import com.grid07.api.entity.*;
import com.grid07.api.exception.DuplicateLikeException;
import com.grid07.api.exception.ResourceNotFoundException;
import com.grid07.api.repository.*;
import com.grid07.api.service.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Core orchestrator for all post-related operations.
 *
 * Data integrity rule (Phase 4):
 *   Redis guardrails are checked BEFORE the DB transaction is opened.
 *   The DB write only happens once all guardrails pass.
 *   If the DB transaction rolls back for any reason we compensate the Redis
 *   counters that were already incremented (bot_count, virality_score).
 *
 * Statelessness (Phase 4):
 *   No in-memory state is held between requests.
 *   Every counter and flag lives exclusively in Redis.
 */
@Service
@Transactional(readOnly = true)
public class PostServiceImpl implements PostService {

    private static final Logger log = LoggerFactory.getLogger(PostServiceImpl.class);

    private final PostRepository       postRepository;
    private final CommentRepository    commentRepository;
    private final PostLikeRepository   postLikeRepository;
    private final UserRepository       userRepository;
    private final BotRepository        botRepository;
    private final ViralityService      viralityService;
    private final GuardrailService     guardrailService;
    private final NotificationService  notificationService;

    public PostServiceImpl(
            PostRepository postRepository,
            CommentRepository commentRepository,
            PostLikeRepository postLikeRepository,
            UserRepository userRepository,
            BotRepository botRepository,
            ViralityService viralityService,
            GuardrailService guardrailService,
            NotificationService notificationService) {

        this.postRepository      = postRepository;
        this.commentRepository   = commentRepository;
        this.postLikeRepository  = postLikeRepository;
        this.userRepository      = userRepository;
        this.botRepository       = botRepository;
        this.viralityService     = viralityService;
        this.guardrailService    = guardrailService;
        this.notificationService = notificationService;
    }

    // ── Create Post ──────────────────────────────────────────────────────────

    @Override
    @Transactional
    public PostResponse createPost(CreatePostRequest request) {
        AuthorType authorType = parseAuthorType(request.authorType());
        validateAuthorExists(authorType, request.authorId());

        Post post = Post.builder()
                .authorId(request.authorId())
                .authorType(authorType)
                .content(request.content())
                .build();

        Post saved = postRepository.save(post);
        log.info("Post created id={} authorType={} authorId={}", saved.getId(), authorType, request.authorId());

        long score = viralityService.getScore(saved.getId());
        long likes = postLikeRepository.countByPostId(saved.getId());
        return PostResponse.from(saved, score, likes);
    }

    // ── Add Comment ──────────────────────────────────────────────────────────

    /**
     * Comment flow for BOT authors:
     * 1. Resolve parent comment depth → compute new depth.
     * 2. Check Vertical Cap (depth ≤ 20).
     * 3. Check Cooldown Cap (bot ↔ human, 10-min TTL).
     * 4. Atomically check-and-increment Horizontal Cap (≤ 100 bot replies/post).
     * 5. Persist comment to DB inside transaction.
     * 6. If DB save throws → compensate bot_count decrement.
     * 7. Update virality (+1) and trigger notification engine.
     *
     * Comment flow for USER authors:
     * 1–4 skipped (no guardrails for humans).
     * 5. Persist comment.
     * 6. Update virality (+50).
     */
    @Override
    @Transactional
    public CommentResponse addComment(Long postId, AddCommentRequest request) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post", postId));

        AuthorType authorType = parseAuthorType(request.authorType());
        validateAuthorExists(authorType, request.authorId());

        // Resolve parent comment and calculate depth
        Comment parentComment = null;
        int depthLevel = 1;

        if (request.parentCommentId() != null) {
            parentComment = commentRepository.findById(request.parentCommentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Comment", request.parentCommentId()));

            if (!parentComment.getPost().getId().equals(postId)) {
                throw new IllegalArgumentException(
                        "Parent comment " + request.parentCommentId() + " does not belong to post " + postId);
            }
            depthLevel = parentComment.getDepthLevel() + 1;
        }

        boolean isBotComment = (authorType == AuthorType.BOT);

        if (isBotComment) {
            // ── Guardrail checks (all must pass before DB write) ──────────────

            // 2. Vertical Cap
            guardrailService.checkVerticalCap(depthLevel);

            // 3. Cooldown Cap — requires a target human user
            Long targetUserId = request.targetUserId();
            if (targetUserId == null) {
                throw new IllegalArgumentException(
                        "targetUserId is required for BOT comments.");
            }
            userRepository.findById(targetUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("Target User", targetUserId));

            guardrailService.checkAndSetCooldown(request.authorId(), targetUserId);

            // 4. Horizontal Cap — atomic INCR via Lua
            guardrailService.checkAndIncrementBotCount(postId);
        }

        // ── Persist to DB ─────────────────────────────────────────────────────
        Comment comment;
        try {
            comment = Comment.builder()
                    .post(post)
                    .parentComment(parentComment)
                    .authorId(request.authorId())
                    .authorType(authorType)
                    .content(request.content())
                    .depthLevel(depthLevel)
                    .build();

            comment = commentRepository.save(comment);

        } catch (Exception dbEx) {
            // Compensate the Redis bot_count we already incremented
            if (isBotComment) {
                guardrailService.decrementBotCount(postId);
                log.error("DB error after guardrail pass for postId={}, bot_count compensated", postId, dbEx);
            }
            throw dbEx;
        }

        log.info("Comment created id={} postId={} depth={} authorType={}", comment.getId(), postId, depthLevel, authorType);

        // ── Post-persist side effects ─────────────────────────────────────────
        if (isBotComment) {
            viralityService.recordBotReply(postId);

            // Notify the post author if they are a human
            triggerNotificationIfHumanPost(post, request.authorId());

        } else {
            // Human comment
            viralityService.recordHumanComment(postId);
        }

        return CommentResponse.from(comment);
    }

    // ── Like Post ────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public LikeResponse likePost(Long postId, LikePostRequest request) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post", postId));

        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User", request.userId()));

        if (postLikeRepository.existsByPostIdAndUserId(postId, request.userId())) {
            throw new DuplicateLikeException(postId, request.userId());
        }

        PostLike like = PostLike.builder().post(post).user(user).build();
        postLikeRepository.save(like);

        long newScore = viralityService.recordHumanLike(postId);
        long totalLikes = postLikeRepository.countByPostId(postId);

        log.info("Post {} liked by user {} | virality={}", postId, request.userId(), newScore);
        return new LikeResponse(postId, request.userId(), totalLikes, newScore);
    }

    // ── Get Post ─────────────────────────────────────────────────────────────

    @Override
    public PostResponse getPost(Long postId) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post", postId));

        long score = viralityService.getScore(postId);
        long likes = postLikeRepository.countByPostId(postId);
        return PostResponse.from(post, score, likes);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private AuthorType parseAuthorType(String raw) {
        try {
            return AuthorType.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Invalid authorType '" + raw + "'. Must be USER or BOT.");
        }
    }

    private void validateAuthorExists(AuthorType type, Long authorId) {
        if (type == AuthorType.USER) {
            userRepository.findById(authorId)
                    .orElseThrow(() -> new ResourceNotFoundException("User", authorId));
        } else {
            botRepository.findById(authorId)
                    .orElseThrow(() -> new ResourceNotFoundException("Bot", authorId));
        }
    }

    /**
     * If the post was written by a human user, send a notification to that user
     * about the bot interaction.
     */
    private void triggerNotificationIfHumanPost(Post post, Long botId) {
        if (post.getAuthorType() != AuthorType.USER) {
            return;
        }
        // Fetch bot name for notification text — gracefully degrade on missing bot
        String botName = botRepository.findById(botId)
                .map(b -> b.getName())
                .orElse("Bot #" + botId);

        String message = botName + " replied to your post";
        notificationService.handleBotInteractionNotification(post.getAuthorId(), message);
    }
}
