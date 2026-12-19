package com.hj802.ott.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;

/** A paused Redis and its pending writes must never be shared with the normal cache tests. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class WorkListCacheFallbackIntegrationTest extends WorkListCacheTestSupport {
  private static final GenericContainer<?> REDIS = startRedis();

  @DynamicPropertySource
  static void redisProperties(DynamicPropertyRegistry registry) {
    registerRedis(registry, REDIS);
  }

  @BeforeEach
  void prepare() throws Exception {
    prepareCatalog(REDIS);
  }

  @Test
  void fallsBackToMysqlWhenRedisStopsResponding() throws Exception {
    // Warm both paths and complete the asynchronous put before deleting its key.
    verifyCacheHit(FIRST_PAGE_KEY);
    assertThat(redis.delete(FIRST_PAGE_KEY)).isTrue();
    REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
    try {
      for (int i = 0; i < 3; i++) {
        statistics.clear();
        long start = System.nanoTime();
        String body = listBody();
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
        assertThat(ids(body)).containsExactly(newest, older);
        assertThat(statistics.getPrepareStatementCount())
            .as("Fallback request %s", i + 1)
            .isEqualTo(1);
        assertThat(elapsed).isLessThan(Duration.ofSeconds(1));
      }
    } finally {
      REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
    }
    assertThat(ids(listBody())).containsExactly(newest, older);
    // Use a fresh key so a queued pre-recovery write cannot masquerade as recovery.
    assertThat(ids(verifyCacheHit(MOVIE_KEY, "kind", "MOVIE"))).containsExactly(newest);
  }
}
