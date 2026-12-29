package com.safiq.crawler.robots;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RobotsTxtManager {

  private static final Logger log = LoggerFactory.getLogger(RobotsTxtManager.class);

  private final HttpClient httpClient;
  private final String userAgent;
  private final Duration timeout;
  private final ConcurrentHashMap<String, RobotsRules> cache = new ConcurrentHashMap<>();

  public RobotsTxtManager(HttpClient httpClient, String userAgent, Duration timeout) {
    this.httpClient = httpClient;
    this.userAgent = userAgent;
    this.timeout = timeout;
  }

  public RobotsRules rulesFor(URI uri) {
    String origin = uri.getScheme() + "://" + uri.getAuthority();
    return cache.computeIfAbsent(origin, this::fetchRules);
  }

  private RobotsRules fetchRules(String origin) {
    try {
      URI robotsUri = URI.create(origin + "/robots.txt");
      HttpRequest req =
          HttpRequest.newBuilder(robotsUri)
              .timeout(timeout)
              .header("User-Agent", userAgent)
              .GET()
              .build();
      HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
      if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
        log.debug("Loaded robots.txt for {}", origin);
        return RobotsRules.parse(resp.body(), userAgent);
      }
    } catch (Exception ex) {
      log.debug("Could not fetch robots.txt for {}: {}", origin, ex.getMessage());
    }
    return RobotsRules.allowAll();
  }
}
