package com.safiq.crawler.robots;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RobotsRulesTest {

  @Test
  void enforcesDisallowAllowPrecedenceAndCrawlDelay() {
    String robots =
        """
        User-agent: *
        Disallow: /private/
        Allow: /private/public-info
        Crawl-delay: 0.5
        """;

    RobotsRules rules = RobotsRules.parse(robots, "SafiqVirtualCrawler/1.0");

    assertThat(rules.isAllowed("/")).isTrue();
    assertThat(rules.isAllowed("/private/secret")).isFalse();
    assertThat(rules.isAllowed("/private/public-info")).isTrue();
    assertThat(rules.crawlDelayMs()).hasValue(500L);
  }
}
