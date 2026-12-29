package com.safiq.crawler.config;

import java.nio.file.Path;
import java.time.Duration;

public record CrawlerConfig(
    String seedUrl,
    int maxDepth,
    int maxPages,
    int maxConcurrency,
    long politenessDelayMs,
    Duration requestTimeout,
    String userAgent,
    boolean sameDomainOnly,
    String outputFormat,
    Path outputPath,
    int maxRetries) {

  public static final int DEFAULT_MAX_RETRIES = 3;

  public CrawlerConfig(
      String seedUrl,
      int maxDepth,
      int maxPages,
      int maxConcurrency,
      long politenessDelayMs,
      Duration requestTimeout,
      String userAgent,
      boolean sameDomainOnly,
      String outputFormat,
      Path outputPath) {
    this(
        seedUrl,
        maxDepth,
        maxPages,
        maxConcurrency,
        politenessDelayMs,
        requestTimeout,
        userAgent,
        sameDomainOnly,
        outputFormat,
        outputPath,
        DEFAULT_MAX_RETRIES);
  }

  public static CrawlerConfig fromEnv(String seedUrlOverride) {
    String seed = seedUrlOverride != null ? seedUrlOverride : env("CRAWL_SEED_URL", "");
    return new CrawlerConfig(
        seed,
        Integer.parseInt(env("CRAWL_MAX_DEPTH", "2")),
        Integer.parseInt(env("CRAWL_MAX_PAGES", "100")),
        Integer.parseInt(env("CRAWL_MAX_CONCURRENCY", "16")),
        Long.parseLong(env("CRAWL_POLITENESS_DELAY_MS", "200")),
        Duration.ofMillis(Long.parseLong(env("CRAWL_TIMEOUT_MS", "10000"))),
        env("CRAWL_USER_AGENT", "SafiqVirtualCrawler/1.0 (+https://github.com/getSafiq)"),
        Boolean.parseBoolean(env("CRAWL_SAME_DOMAIN_ONLY", "true")),
        env("CRAWL_OUTPUT_FORMAT", "json"),
        Path.of(env("CRAWL_OUTPUT_PATH", "crawl-export.json")),
        Integer.parseInt(env("CRAWL_MAX_RETRIES", String.valueOf(DEFAULT_MAX_RETRIES))));
  }

  private static String env(String key, String fallback) {
    String val = System.getenv(key);
    return (val == null || val.isBlank()) ? fallback : val.trim();
  }
}