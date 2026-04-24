package com.grid07.api.service;

import com.grid07.api.config.RedisKeys;
import com.grid07.api.service.impl.ViralityServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ViralityServiceTest {

    @Autowired
    private ViralityServiceImpl viralityService;

    @Autowired
    private StringRedisTemplate redis;

    private static final Long POST_ID = 888L;

    @BeforeEach
    void cleanRedis() {
        redis.delete(RedisKeys.viralityScore(POST_ID));
    }

    @Test
    @DisplayName("Bot reply adds +1")
    void botReply_addsOnePoint() {
        long score = viralityService.recordBotReply(POST_ID);
        assertThat(score).isEqualTo(1L);
    }

    @Test
    @DisplayName("Human like adds +20")
    void humanLike_addsTwentyPoints() {
        long score = viralityService.recordHumanLike(POST_ID);
        assertThat(score).isEqualTo(20L);
    }

    @Test
    @DisplayName("Human comment adds +50")
    void humanComment_addsFiftyPoints() {
        long score = viralityService.recordHumanComment(POST_ID);
        assertThat(score).isEqualTo(50L);
    }

    @Test
    @DisplayName("Score accumulates correctly across multiple interactions")
    void accumulatesCorrectly() {
        viralityService.recordBotReply(POST_ID);       // +1  → 1
        viralityService.recordHumanLike(POST_ID);      // +20 → 21
        viralityService.recordHumanComment(POST_ID);   // +50 → 71

        assertThat(viralityService.getScore(POST_ID)).isEqualTo(71L);
    }

    @Test
    @DisplayName("getScore returns 0 for posts with no interactions")
    void getScore_returnsZeroForUnknownPost() {
        assertThat(viralityService.getScore(Long.MAX_VALUE)).isEqualTo(0L);
    }
}
