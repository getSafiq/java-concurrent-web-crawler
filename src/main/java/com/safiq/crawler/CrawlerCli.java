package com.safiq.crawler;

import java.nio.file.Path;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.safiq.crawler.config.CrawlerConfig;
import com.safiq.crawler.engine.VirtualThreadWebCrawler;
import com.safiq.crawler.export.CrawlExporter;
import com.safiq.crawler.model.CrawlResult;

public class CrawlerCli {

  private static final Logger log = LoggerFactory.getLogger(CrawlerCli.class);

  public static void main(String[] args) throws Exception {
    CrawlerConfig base = CrawlerConfig.fromEnv(null);
    String url = base.seedUrl();
    int maxDepth = base.maxDepth();
    int maxPages = base.maxPages();
    int concurrency = base.maxConcurrency();
    long delayMs = base.politenessDelayMs();
    int maxRetries = base.maxRetries();
    String format = base.outputFormat();
    Path output = base.outputPath();

    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--url" -> url = args[++i];
        case "--max-depth" -> maxDepth = Integer.parseInt(args[++i]);
        case "--max-pages" -> maxPages = Integer.parseInt(args[++i]);
        case "--concurrency" -> concurrency = Integer.parseInt(args[++i]);
        case "--delay-ms" -> delayMs = Long.parseLong(args[++i]);
        case "--format" -> format = args[++i];
        case "--output" -> output = Path.of(args[++i]);
        case "--max-retries" -> maxRetries = Integer.parseInt(args[++i]);
        case "--help", "-h" -> {
          printUsage();
          return;
        }
        default -> {}
      }
    }

    if (url == null || url.isBlank()) {
      printUsage();
      System.exit(1);
    }

    CrawlerConfig config =
        new CrawlerConfig(
            url,
            maxDepth,
            maxPages,
            concurrency,
            delayMs,
            Duration.ofSeconds(10),
            base.userAgent(),
            base.sameDomainOnly(),
            format,
            output,
            maxRetries);

    VirtualThreadWebCrawler crawler = new VirtualThreadWebCrawler(config);
    CrawlResult result = crawler.crawl();
    new CrawlExporter().export(result, config.outputFormat(), config.outputPath());
    log.info(
        "Exported {} pages ({} indexed terms) to {}",
        result.pagesCrawled(),
        result.invertedIndex().size(),
        config.outputPath());
  }

  private static void printUsage() {
    System.out.println(
        """
        Usage: java -jar crawler.jar --url <seed-url> [options]
          --max-depth <n>     Maximum link depth (default: 2)
          --max-pages <n>     Maximum pages to crawl (default: 100)
          --concurrency <n>   Max concurrent virtual threads (default: 16)
          --delay-ms <ms>     Per-host politeness delay in ms (default: 200)
          --format <fmt>      Export format: json | ndjson | csv (default: json)
          --output <path>     Output file path (default: crawl-export.json)
          --max-retries <n>   Max retries for HTTP 429/503 responses (default: 3)
        """);
  }
}
