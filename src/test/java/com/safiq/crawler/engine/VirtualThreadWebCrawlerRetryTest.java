package com.safiq.crawler.engine;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.safiq.crawler.config.CrawlerConfig;
import com.safiq.crawler.model.CrawlResult;
import com.sun.net.httpserver.HttpServer;

class VirtualThreadWebCrawlerRetryTest {

  private HttpServer server;
  private String baseUrl;

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    server.createContext(
        "/robots.txt",
        exchange -> {
          byte[] bytes = "User-agent: *\nAllow: /\n".getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "text/plain");
          exchange.sendResponseHeaders(200, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    server.start();
  }

  @AfterEach
  void stopServer() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void retries429WithRetryAfterAnd503WithBackoffUntilSuccess() throws Exception {
    AtomicInteger attempts = new AtomicInteger();
    server.createContext(
        "/flaky",
        exchange -> {
          try {
            int attempt = attempts.incrementAndGet();
            if (attempt == 1) {
              exchange.getResponseHeaders().add("Retry-After", "1");
              exchange.sendResponseHeaders(429, -1);
            } else if (attempt == 2) {
              exchange.sendResponseHeaders(503, -1);
            } else {
              byte[] body =
                  "<html><head><title>Recovered</title></head><body>ok</body></html>"
                      .getBytes(StandardCharsets.UTF_8);
              exchange.getResponseHeaders().add("Content-Type", "text/html");
              exchange.sendResponseHeaders(200, body.length);
              exchange.getResponseBody().write(body);
            }
          } finally {
            exchange.close();
          }
        });

    long startMs = System.currentTimeMillis();
    CrawlResult result =
        new VirtualThreadWebCrawler(configFor("/flaky", 3), 50L, 500L).crawl();
    long elapsedMs = System.currentTimeMillis() - startMs;

    assertThat(attempts.get()).isEqualTo(3);
    assertThat(elapsedMs).isGreaterThanOrEqualTo(950L);
    assertThat(result.pagesCrawled()).isEqualTo(1);
    assertThat(result.errorCount()).isZero();
    assertThat(result.pages().get(0).statusCode()).isEqualTo(200);
    assertThat(result.pages().get(0).title()).isEqualTo("Recovered");
  }

  @Test
  void stopsAfterMaxRetriesAreExhausted() throws Exception {
    AtomicInteger attempts = new AtomicInteger();
    server.createContext(
        "/always-503",
        exchange -> {
          try {
            attempts.incrementAndGet();
            exchange.sendResponseHeaders(503, -1);
          } finally {
            exchange.close();
          }
        });

    long startMs = System.currentTimeMillis();
    CrawlResult result =
        new VirtualThreadWebCrawler(configFor("/always-503", 2), 25L, 200L).crawl();
    long elapsedMs = System.currentTimeMillis() - startMs;

    assertThat(attempts.get()).isEqualTo(3);
    assertThat(elapsedMs).isGreaterThanOrEqualTo(70L);
    assertThat(result.pagesCrawled()).isEqualTo(1);
    assertThat(result.pages().get(0).statusCode()).isEqualTo(503);
  }

  @Test
  void doesNotRetryNonTransientStatusCodes() throws Exception {
    AtomicInteger attempts = new AtomicInteger();
    server.createContext(
        "/missing",
        exchange -> {
          try {
            attempts.incrementAndGet();
            exchange.sendResponseHeaders(404, -1);
          } finally {
            exchange.close();
          }
        });

    CrawlResult result =
        new VirtualThreadWebCrawler(configFor("/missing", 3), 25L, 200L).crawl();

    assertThat(attempts.get()).isEqualTo(1);
    assertThat(result.pagesCrawled()).isEqualTo(1);
    assertThat(result.pages().get(0).statusCode()).isEqualTo(404);
  }

  @Test
  void computesDelayFromRetryAfterSecondsHttpDateAndExponentialBackoff() {
    Instant now = Instant.parse("2026-12-29T12:00:00Z");
    String futureDate =
        DateTimeFormatter.RFC_1123_DATE_TIME.format(now.plusSeconds(3).atOffset(ZoneOffset.UTC));
    String pastDate =
        DateTimeFormatter.RFC_1123_DATE_TIME.format(now.minusSeconds(5).atOffset(ZoneOffset.UTC));

    assertThat(VirtualThreadWebCrawler.computeRetryDelayMs("2", 0, 100L, 1000L, now))
        .isEqualTo(2000L);
    assertThat(VirtualThreadWebCrawler.computeRetryDelayMs(futureDate, 0, 100L, 1000L, now))
        .isEqualTo(3000L);
    assertThat(VirtualThreadWebCrawler.computeRetryDelayMs(pastDate, 0, 100L, 1000L, now))
        .isZero();

    // Missing / malformed header falls back to capped exponential backoff with jitter
    assertThat(VirtualThreadWebCrawler.computeRetryDelayMs(null, 0, 100L, 300L, now))
        .isBetween(100L, 120L);
    assertThat(VirtualThreadWebCrawler.computeRetryDelayMs("invalid", 1, 100L, 300L, now))
        .isBetween(200L, 240L);
    assertThat(VirtualThreadWebCrawler.computeRetryDelayMs(null, 2, 100L, 300L, now))
        .isEqualTo(300L);
  }

  private CrawlerConfig configFor(String path, int maxRetries) {
    return new CrawlerConfig(
        baseUrl + path,
        0,
        5,
        2,
        0,
        Duration.ofSeconds(5),
        "SafiqVirtualCrawler/1.0",
        true,
        "json",
        Path.of("unused.json"),
        maxRetries);
  }
}