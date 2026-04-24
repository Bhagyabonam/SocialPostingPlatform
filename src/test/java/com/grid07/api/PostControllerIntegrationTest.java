package com.grid07.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grid07.api.config.RedisKeys;
import com.grid07.api.dto.request.*;
import com.grid07.api.entity.Bot;
import com.grid07.api.entity.User;
import com.grid07.api.repository.BotRepository;
import com.grid07.api.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PostControllerIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired BotRepository botRepository;
    @Autowired StringRedisTemplate redis;

    private User testUser;
    private Bot  testBot;

    @BeforeEach
    void setUp() {
        testUser = userRepository.save(User.builder().username("testuser_" + System.nanoTime()).isPremium(false).build());
        testBot  = botRepository.save(Bot.builder().name("TestBot_" + System.nanoTime()).personaDescription("Test bot").build());
    }

    // ── Create Post ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /api/posts - user creates post successfully")
    void createPost_userAuthor_returns201() throws Exception {
        CreatePostRequest req = new CreatePostRequest(testUser.getId(), "USER", "Hello world!");

        mockMvc.perform(post("/api/posts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.content").value("Hello world!"))
                .andExpect(jsonPath("$.authorType").value("USER"))
                .andExpect(jsonPath("$.viralityScore").value(0));
    }

    @Test
    @DisplayName("POST /api/posts - missing content returns 400")
    void createPost_missingContent_returns400() throws Exception {
        String body = """
                {"authorId": %d, "authorType": "USER", "content": ""}
                """.formatted(testUser.getId());

        mockMvc.perform(post("/api/posts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("content"));
    }

    // ── Like Post ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /api/posts/{postId}/like - increments virality by 20")
    void likePost_incrementsVirality() throws Exception {
        // Create a post
        Long postId = createUserPost("Likeable post");

        // Clean Redis score
        redis.delete(RedisKeys.viralityScore(postId));

        LikePostRequest likeReq = new LikePostRequest(testUser.getId());
        mockMvc.perform(post("/api/posts/{id}/like", postId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(likeReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viralityScore").value(20))
                .andExpect(jsonPath("$.totalLikes").value(1));
    }

    @Test
    @DisplayName("POST /api/posts/{postId}/like - duplicate like returns 409")
    void likePost_duplicate_returns409() throws Exception {
        Long postId = createUserPost("Post to double-like");

        LikePostRequest likeReq = new LikePostRequest(testUser.getId());
        String body = objectMapper.writeValueAsString(likeReq);

        mockMvc.perform(post("/api/posts/{id}/like", postId)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/posts/{id}/like", postId)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    // ── Add Comment (User) ───────────────────────────────────────────────────

    @Test
    @DisplayName("POST /api/posts/{postId}/comments - human comment returns 201")
    void addComment_humanAuthor_returns201() throws Exception {
        Long postId = createUserPost("Post for commenting");

        AddCommentRequest req = new AddCommentRequest(
                testUser.getId(), "USER", "Nice post!", null, null);

        mockMvc.perform(post("/api/posts/{id}/comments", postId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.depthLevel").value(1))
                .andExpect(jsonPath("$.authorType").value("USER"));
    }

    // ── Add Comment (Bot) ────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /api/posts/{postId}/comments - bot comment passes guardrails")
    void addComment_botAuthor_passesGuardrails() throws Exception {
        Long postId = createUserPost("Post for bot reply");
        redis.delete(RedisKeys.botCount(postId));
        redis.delete(RedisKeys.cooldown(testBot.getId(), testUser.getId()));

        AddCommentRequest req = new AddCommentRequest(
                testBot.getId(), "BOT", "Great post!", null, testUser.getId());

        mockMvc.perform(post("/api/posts/{id}/comments", postId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorType").value("BOT"))
                .andExpect(jsonPath("$.depthLevel").value(1));
    }

    @Test
    @DisplayName("Bot comment without targetUserId returns 400")
    void addComment_botWithoutTargetUser_returns400() throws Exception {
        Long postId = createUserPost("Post");

        AddCommentRequest req = new AddCommentRequest(
                testBot.getId(), "BOT", "Reply", null, null); // no targetUserId

        mockMvc.perform(post("/api/posts/{id}/comments", postId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/posts/{postId} - returns post with virality score")
    void getPost_returnsPostWithVirality() throws Exception {
        Long postId = createUserPost("Get me post");

        mockMvc.perform(get("/api/posts/{id}", postId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(postId))
                .andExpect(jsonPath("$.viralityScore").isNumber());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Long createUserPost(String content) throws Exception {
        CreatePostRequest req = new CreatePostRequest(testUser.getId(), "USER", content);
        String responseBody = mockMvc.perform(post("/api/posts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return objectMapper.readTree(responseBody).get("id").asLong();
    }
}
