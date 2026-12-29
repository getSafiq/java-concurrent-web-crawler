package com.safiq.crawler.model;

import java.time.Instant;
import java.util.List;

public record CrawledPage(
    String url,
    int depth,
    int statusCode,
    String title,
    String description,
    int wordCount,
    List<String> outboundLinks,
    long fetchDurationMs,
    Instant crawledAt) {}
