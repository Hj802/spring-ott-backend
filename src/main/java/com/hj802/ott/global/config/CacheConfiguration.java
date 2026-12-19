package com.hj802.ott.global.config;

import com.hj802.ott.catalog.dto.WorkCardResponse;
import com.hj802.ott.catalog.service.WorkService;
import com.hj802.ott.global.web.PageResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;

/**
 * Server-side cache switch. {@code spring.cache.type} is {@code none} (no cache) or {@code redis},
 * so the same build can be measured with the cache on and off.
 *
 * <p>The cache advice runs before the transaction advice: a hit then returns without opening a
 * transaction, so it does not borrow a database connection.
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching(order = Ordered.HIGHEST_PRECEDENCE)
public class CacheConfiguration implements CachingConfigurer {
  private static final int CLEAR_BATCH_SIZE = 1000;

  /**
   * Values are stored as JSON of one fixed type. No class names are written to Redis, so a value in
   * Redis cannot choose which class is instantiated on read.
   */
  @Bean
  RedisCacheManagerBuilderCustomizer workListCacheSettings(
      ObjectMapper objectMapper,
      RedisConnectionFactory connectionFactory,
      @Value("${ott.cache.work-list.ttl}") Duration ttl) {
    JavaType type =
        objectMapper
            .getTypeFactory()
            .constructParametricType(PageResponse.class, WorkCardResponse.class);
    RedisCacheConfiguration configuration =
        RedisCacheConfiguration.defaultCacheConfig()
            .entryTtl(ttl)
            .disableCachingNullValues()
            .serializeValuesWith(
                SerializationPair.fromSerializer(
                    new JacksonJsonRedisSerializer<>(objectMapper, type)));
    // Admin changes clear the whole cache. SCAN in batches instead of the default KEYS, which
    // blocks Redis while it walks every key.
    RedisCacheWriter writer =
        RedisCacheWriter.nonLockingRedisCacheWriter(
            connectionFactory, BatchStrategies.scan(CLEAR_BATCH_SIZE));
    return builder ->
        builder
            .cacheWriter(writer)
            .withCacheConfiguration(WorkService.WORK_LIST_CACHE, configuration);
  }

  /** A cache failure is logged and treated as a miss, so the list is served from MySQL. */
  @Override
  public CacheErrorHandler errorHandler() {
    return new LoggingCacheErrorHandler();
  }
}
