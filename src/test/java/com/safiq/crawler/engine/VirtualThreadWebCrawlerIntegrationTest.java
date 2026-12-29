package com.safiq.crawler.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.safiq.crawler.config.CrawlerConfig;
import com.safiq.crawler.export.CrawlExporter;
import com.safiq.crawler.model.CrawlResult;
import com.safiq.crawler.model.CrawledPage;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VirtualThreadWebCrawlerIntegrationTest {

  private HttpServer server;
  private String baseUrl;

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

    respond("/robots.txt", "text/plain", "User-agent: *\nDisallow: /private/\n");
    respond(
        "/",
        "text/html",
        "<html><head><title>Home</title></head><body><h1>Home Portal</h1>"
            + "<a href='/docs'>Docs</a><a href='/private/secret'>Secret</a></body></html>");
    respond(
        "/docs",
        "text/html",
        "<html><head><title>Docs</title></head><body><p>Java virtual threads documentation</p>"
            + "<a href='/docs/deep'>Deep</a></body></html>");
    respond(
        "/docs/deep",
        "text/html",
        "<html><head><title>Deep</title></head><body><p>Deep page</p>"
            + "<a href='/docs/too-deep'>Too Deep</a></body></html>");
    respond(
        "/docs/too-deep",
        "text/html",
        "<html><head><title>Too Deep</title></head><body><p>Beyond depth limit</p></body></html>");
    respond(
        "/private/secret",
        "text/html",
        "<html><head><title>Secret</title></head><body><p>Should not crawl</p></body></html>");
    server.start();
  }

  @AfterEach
  void stopServer() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void crawlsConcurrentlyRespectingRobotsDepthAndExportsIndex(@TempDir Path tempDir)
      throws Exception {
    Path jsonOut = tempDir.resolve("index.json");
    Path csvOut = tempDir.resolve("pages.csv");

    CrawlerConfig config =
        new CrawlerConfig(
            baseUrl + "/",
            2,
            20,
            8,
            25,
            Duration.ofSeconds(5),
            "SafiqVirtualCrawler/1.0",
            true,
            "json",
            jsonOut);

    CrawlResult result = new VirtualThreadWebCrawler(config).crawl();

    assertThat(result.pagesCrawled()).isEqualTo(3);
    assertThat(result.pagesSkippedByRobots()).isEqualTo(1);
    assertThat(result.errorCount()).isZero();
    assertThat(result.pages())
        .extracting(CrawledPage::title)
        .containsExactlyInAnyOrder("Home", "Docs", "Deep");
    assertThat(result.invertedIndex()).containsKey("virtual");

    CrawlExporter exporter = new CrawlExporter();
    exporter.export(result, "json", jsonOut);
    exporter.export(result, "csv", csvOut);

    assertThat(Files.readString(jsonOut)).contains("invertedIndex").contains("virtual");
    assertThat(Files.readString(csvOut)).contains("url,depth,status_code").contains("Docs");
  }

  private void respond(String path, String contentType, String body) {
    server.createContext(
        path,
        exchange -> {
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", contentType);
          exchange.sendResponseHeaders(200, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
  }
}
