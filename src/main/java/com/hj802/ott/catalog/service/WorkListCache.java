package com.hj802.ott.catalog.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

/**
 * Clears the public work list cache after an admin change that the list can show. Called after the
 * change is committed, so a request that misses afterwards reads the new rows.
 *
 * <p>A list request that read the old rows before the commit can still store them after this clear;
 * that entry stays until its TTL ends. A failed clear (Redis down) is logged and the admin change
 * still succeeds, since it is already committed; the TTL bounds the stale time there too.
 */
@Component
public class WorkListCache {
  private static final Logger log = LoggerFactory.getLogger(WorkListCache.class);

  private final CacheManager cacheManager;

  public WorkListCache(CacheManager cacheManager) {
    this.cacheManager = cacheManager;
  }

  public void evictAll() {
    Cache cache = cacheManager.getCache(WorkService.WORK_LIST_CACHE);
    if (cache == null) {
      return;
    }
    try {
      cache.invalidate();
    } catch (RuntimeException exception) {
      log.warn("Work list cache clear failed; entries expire by TTL", exception);
    }
  }
}
