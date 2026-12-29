package com.safiq.crawler.engine;

import com.safiq.crawler.config.CrawlerConfig;
import com.safiq.crawler.index.InvertedIndex;
import com.safiq.crawler.model.CrawlResult;
import com.safiq.crawler.model.CrawledPage;
import com.safiq.crawler.politeness.HostRateLimiter;
import com.safiq.crawler.robots.RobotsRules;
import com.safiq.crawler.robots.RobotsTxtManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VirtualThreadWebCrawler {

  private static final Logger log = LoggerFactory.getLogger(VirtualThreadWebCrawler.class);

  private final CrawlerConfig config;
  private final HttpClient httpClient;
  private final RobotsTxtManager robotsManager;
  private final HostRateLimiter rateLimiter;

  public VirtualThreadWebCrawler(CrawlerConfig config) {
    this.config = config;
    this.httpClient =
        HttpClient.newBuilder()
            .connectTimeout(config.requestTimeout())
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    this.robotsManager =
        new RobotsTxtManager(httpClient, config.userAgent(), config.requestTimeout());
    this.rateLimiter = new HostRateLimiter();
  }

  public CrawlResult crawl() throws InterruptedException {
    Instant startedAt = Instant.now();
    URI seedUri = normalizeUri(URI.create(config.seedUrl()));
    String seedHost = seedUri.getHost();

    Set<String> visited = ConcurrentHashMap.newKeySet();
    ConcurrentLinkedQueue<CrawledPage> pages = new ConcurrentLinkedQueue<>();
    InvertedIndex invertedIndex = new InvertedIndex();
    AtomicInteger scheduledCount = new AtomicInteger(0);
    AtomicInteger inFlight = new AtomicInteger(0);
    AtomicInteger skippedByRobots = new AtomicInteger(0);
    AtomicInteger errorCount = new AtomicInteger(0);
    Semaphore permits = new Semaphore(Math.max(1, config.maxConcurrency()));
    CountDownLatch done = new CountDownLatch(1);

    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      submitIfEligible(
          seedUri,
          0,
          seedHost,
          visited,
          scheduledCount,
          inFlight,
          permits,
          executor,
          pages,
          invertedIndex,
          skippedByRobots,
          errorCount,
          done);
      if (inFlight.get() > 0) {
        done.await();
      }
    }

    List<CrawledPage> sortedPages = new ArrayList<>(pages);
    sortedPages.sort((a, b) -> a.url().compareTo(b.url()));
    Instant finishedAt = Instant.now();
    log.info(
        "Crawl finished seed={} pages={} skippedByRobots={} errors={}",
        config.seedUrl(),
        sortedPages.size(),
        skippedByRobots.get(),
        errorCount.get());

    return new CrawlResult(
        config.seedUrl(),
        startedAt,
        finishedAt,
        sortedPages.size(),
        skippedByRobots.get(),
        errorCount.get(),
        Collections.unmodifiableList(sortedPages),
        invertedIndex.snapshot());
  }

  private void submitIfEligible(
      URI uri,
      int depth,
      String seedHost,
      Set<String> visited,
      AtomicInteger scheduledCount,
      AtomicInteger inFlight,
      Semaphore permits,
      ExecutorService executor,
      ConcurrentLinkedQueue<CrawledPage> pages,
      InvertedIndex invertedIndex,
      AtomicInteger skippedByRobots,
      AtomicInteger errorCount,
      CountDownLatch done) {
    if (depth > config.maxDepth()) {
      return;
    }
    if (uri.getScheme() == null
        || (!uri.getScheme().equalsIgnoreCase("http")
            && !uri.getScheme().equalsIgnoreCase("https"))) {
      return;
    }
    if (config.sameDomainOnly() && seedHost != null && !seedHost.equalsIgnoreCase(uri.getHost())) {
      return;
    }
    String normalized = uri.toString();
    if (!visited.add(normalized)) {
      return;
    }
    if (scheduledCount.incrementAndGet() > config.maxPages()) {
      return;
    }

    inFlight.incrementAndGet();
    executor.submit(
        () -> {
          try {
            permits.acquire();
            try {
              processUrl(
                  uri,
                  depth,
                  seedHost,
                  visited,
                  scheduledCount,
                  inFlight,
                  permits,
                  executor,
                  pages,
                  invertedIndex,
                  skippedByRobots,
                  errorCount,
                  done);
            } finally {
              permits.release();
            }
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
          } finally {
            if (inFlight.decrementAndGet() == 0) {
              done.countDown();
            }
          }
        });
  }

  private void processUrl(
      URI uri,
      int depth,
      String seedHost,
      Set<String> visited,
      AtomicInteger scheduledCount,
      AtomicInteger inFlight,
      Semaphore permits,
      ExecutorService executor,
      ConcurrentLinkedQueue<CrawledPage> pages,
      InvertedIndex invertedIndex,
      AtomicInteger skippedByRobots,
      AtomicInteger errorCount,
      CountDownLatch done) {
    RobotsRules rules = robotsManager.rulesFor(uri);
    if (!rules.isAllowed(uri.getRawPath())) {
      skippedByRobots.incrementAndGet();
      log.debug("Skipped by robots.txt url={}", uri);
      return;
    }

    long delayMs = Math.max(config.politenessDelayMs(), rules.crawlDelayMs().orElse(0L));
    try {
      rateLimiter.acquire(uri.getHost(), delayMs);
      long t0 = System.currentTimeMillis();
      HttpRequest request =
          HttpRequest.newBuilder(uri)
              .timeout(config.requestTimeout())
              .header("User-Agent", config.userAgent())
              .GET()
              .build();
      HttpResponse<String> response =
          httpClient.send(request, HttpResponse.BodyHandlers.ofString());
      long elapsed = System.currentTimeMillis() - t0;

      String contentType = response.headers().firstValue("Content-Type").orElse("");
      String title = "";
      String description = "";
      int wordCount = 0;
      List<String> outbound = new ArrayList<>();

      if (response.statusCode() >= 200
          && response.statusCode() < 300
          && (contentType.isEmpty() || contentType.contains("text/html"))) {
        Document doc = Jsoup.parse(response.body(), uri.toString());
        title = doc.title();
        Element metaDesc = doc.selectFirst("meta[name=description]");
        if (metaDesc != null) {
          description = metaDesc.attr("content");
        }
        String bodyText = doc.body() != null ? doc.body().text() : "";
        wordCount = invertedIndex.indexDocument(uri.toString(), title + " " + bodyText);

        for (Element link : doc.select("a[href]")) {
          String abs = link.absUrl("href");
          if (!abs.isEmpty()) {
            try {
              URI target = normalizeUri(URI.create(abs));
              outbound.add(target.toString());
              submitIfEligible(
                  target,
                  depth + 1,
                  seedHost,
                  visited,
                  scheduledCount,
                  inFlight,
                  permits,
                  executor,
                  pages,
                  invertedIndex,
                  skippedByRobots,
                  errorCount,
                  done);
            } catch (IllegalArgumentException ignored) {
            }
          }
        }
      }

      pages.add(
          new CrawledPage(
              uri.toString(),
              depth,
              response.statusCode(),
              title,
              description,
              wordCount,
              outbound,
              elapsed,
              Instant.now()));
    } catch (Exception ex) {
      errorCount.incrementAndGet();
      log.warn("Failed crawling url={}: {}", uri, ex.getMessage());
    }
  }

  static URI normalizeUri(URI uri) {
    String path = (uri.getRawPath() == null || uri.getRawPath().isEmpty()) ? "/" : uri.getRawPath();
    return URI.create(
        uri.getScheme().toLowerCase()
            + "://"
            + uri.getAuthority().toLowerCase()
            + path
            + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : ""));
  }
}
