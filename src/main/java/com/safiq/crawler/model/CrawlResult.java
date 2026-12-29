package com.safiq.crawler.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record CrawlResult(
    String seedUrl,
    Instant startedAt,
    Instant finishedAt,
    int pagesCrawled,
    int pagesSkippedByRobots,
    int errorCount,
    List<CrawledPage> pages,
    Map<String, List<String>> invertedIndex) {}
