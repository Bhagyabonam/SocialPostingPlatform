package com.grid07.api.service;

import com.grid07.api.config.AppProperties;
import com.grid07.api.config.RedisKeys;
import com.grid07.api.exception.GuardrailException;
import com.grid07.api.exception.GuardrailException.GuardrailType;
import com.grid07.api.service.impl.GuardrailServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for GuardrailServiceImpl.
 *
 * Requires a running Redis instance (provided by docker-compose or TestContainers).
 * Uses @SpringBootTest to load the full application context including RedisConfig.
 */
@SpringBootTest
@ActiveProfiles("test")
class GuardrailServiceTest {

    @Autowired
    private GuardrailServiceImpl guardrailService;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private AppProperties props;

    private static final Long POST_ID  = 999L;
    private static final Long BOT_ID   = 100L;
    private static final Long USER_ID  = 200L;

    @BeforeEach
    void cleanRedis() {
        // Clean up keys used by tests
        redis.delete(RedisKeys.botCount(POST_ID));
        redis.delete(RedisKeys.cooldown(BOT_ID, USER_ID));
    }

    // ── Horizontal Cap ───────────────────────────────────────────────────────

    @Test
    @DisplayName("Horizontal cap: first 100 requests succeed, 101st is rejected")
    void horizontalCap_exactly100Succeed() {
        int cap = props.getRedis().getBotCountMax(); // 100

        for (int i = 1; i <= cap; i++) {
            long result = guardrailService.checkAndIncrementBotCount(POST_ID);
            assertThat(result).isEqualTo(i);
        }

        // 101st must throw
        assertThatThrownBy(() -> guardrailService.checkAndIncrementBotCount(POST_ID))
                .isInstanceOf(GuardrailException.class)
                .extracting(e -> ((GuardrailException) e).getGuardrailType())
                .isEqualTo(GuardrailType.HORIZONTAL_CAP);
    }

    @Test
    @DisplayName("Spam Test: 200 concurrent requests must result in exactly 100 accepted")
    void horizontalCap_200ConcurrentRequests_exactlyCapAccepted() throws InterruptedException {
        int concurrency = 200;
        int cap = props.getRedis().getBotCountMax(); // 100

        ExecutorService executor = Executors.newFixedThreadPool(concurrency);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch  = new CountDownLatch(concurrency);

        AtomicInteger accepted = new AtomicInteger(0);
        AtomicInteger rejected = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < concurrency; i++) {
            futures.add(executor.submit(() -> {
                try {
                    startLatch.await(); // all threads wait until released simultaneously
                    guardrailService.checkAndIncrementBotCount(POST_ID);
                    accepted.incrementAndGet();
                } catch (GuardrailException e) {
                    rejected.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            }));
        }

        startLatch.countDown(); // fire all 200 threads at once
        doneLatch.await(30, TimeUnit.SECONDS);
        executor.shutdown();

        // Verify exactly cap requests were accepted and the rest rejected
        assertThat(accepted.get()).isEqualTo(cap);
        assertThat(rejected.get()).isEqualTo(concurrency - cap);

        // Verify the actual Redis counter matches the cap
        String storedCount = redis.opsForValue().get(RedisKeys.botCount(POST_ID));
        assertThat(storedCount).isEqualTo(String.valueOf(cap));
    }

    @Test
    @DisplayName("decrementBotCount compensates a previous increment correctly")
    void decrementBotCount_compensatesSuccessfully() {
        guardrailService.checkAndIncrementBotCount(POST_ID); // counter = 1
        guardrailService.decrementBotCount(POST_ID);          // counter = 0

        String storedCount = redis.opsForValue().get(RedisKeys.botCount(POST_ID));
        assertThat(storedCount).isEqualTo("0");
    }

    // ── Vertical Cap ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("Vertical cap: depth 20 is allowed, depth 21 is rejected")
    void verticalCap_boundaries() {
        int maxDepth = props.getRedis().getCommentDepthMax(); // 20

        assertThatCode(() -> guardrailService.checkVerticalCap(maxDepth))
                .doesNotThrowAnyException();

        assertThatThrownBy(() -> guardrailService.checkVerticalCap(maxDepth + 1))
                .isInstanceOf(GuardrailException.class)
                .extracting(e -> ((GuardrailException) e).getGuardrailType())
                .isEqualTo(GuardrailType.VERTICAL_CAP);
    }

    // ── Cooldown Cap ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("Cooldown cap: first interaction sets key, second is blocked")
    void cooldownCap_secondInteractionBlocked() {
        // First interaction — should pass
        assertThatCode(() -> guardrailService.checkAndSetCooldown(BOT_ID, USER_ID))
                .doesNotThrowAnyException();

        // Second interaction within TTL — should be blocked
        assertThatThrownBy(() -> guardrailService.checkAndSetCooldown(BOT_ID, USER_ID))
                .isInstanceOf(GuardrailException.class)
                .extracting(e -> ((GuardrailException) e).getGuardrailType())
                .isEqualTo(GuardrailType.COOLDOWN_CAP);
    }

    @Test
    @DisplayName("Cooldown cap: different bot-human pairs are independent")
    void cooldownCap_differentPairsAreIndependent() {
        Long anotherUserId = USER_ID + 1;
        redis.delete(RedisKeys.cooldown(BOT_ID, anotherUserId));

        assertThatCode(() -> guardrailService.checkAndSetCooldown(BOT_ID, USER_ID))
                .doesNotThrowAnyException();

        // Different user → different key → should pass
        assertThatCode(() -> guardrailService.checkAndSetCooldown(BOT_ID, anotherUserId))
                .doesNotThrowAnyException();
    }
}
