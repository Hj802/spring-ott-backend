package com.hj802.ott.catalog.service;

/**
 * Same-origin poster addresses. Keys are validated relative paths of URL-safe characters (api.md
 * section 6), so they are appended without encoding. Media serving itself is a later task.
 */
public final class PosterUrls {
  static final String BASE_PATH = "/media/posters/";
  static final String DEFAULT_URL = "/images/default-poster.jpg";

  private PosterUrls() {}

  public static String of(String posterKey) {
    return posterKey == null ? DEFAULT_URL : BASE_PATH + posterKey;
  }
}
