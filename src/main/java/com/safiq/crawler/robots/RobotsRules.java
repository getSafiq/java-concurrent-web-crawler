package com.safiq.crawler.robots;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

public class RobotsRules {

  public record Rule(String pathPrefix, boolean allowed) {}

  private final List<Rule> rules;
  private final Long crawlDelayMs;

  public RobotsRules(List<Rule> rules, Long crawlDelayMs) {
    this.rules = List.copyOf(rules);
    this.crawlDelayMs = crawlDelayMs;
  }

  public static RobotsRules allowAll() {
    return new RobotsRules(List.of(), null);
  }

  public static RobotsRules parse(String content, String userAgent) {
    if (content == null || content.isBlank()) {
      return allowAll();
    }
    String uaLower = userAgent == null ? "*" : userAgent.toLowerCase();
    List<Rule> specificRules = new ArrayList<>();
    List<Rule> wildcardRules = new ArrayList<>();
    Long specificDelay = null;
    Long wildcardDelay = null;

    boolean inSpecific = false;
    boolean inWildcard = false;

    for (String rawLine : content.split("\\R")) {
      String line = rawLine.split("#", 2)[0].trim();
      if (line.isEmpty() || !line.contains(":")) {
        continue;
      }
      String[] parts = line.split(":", 2);
      String directive = parts[0].trim().toLowerCase();
      String value = parts[1].trim();

      switch (directive) {
        case "user-agent" -> {
          String agent = value.toLowerCase();
          inWildcard = agent.equals("*");
          inSpecific = !inWildcard && uaLower.contains(agent);
        }
        case "disallow" -> {
          if (!value.isEmpty()) {
            if (inSpecific) specificRules.add(new Rule(value, false));
            else if (inWildcard) wildcardRules.add(new Rule(value, false));
          }
        }
        case "allow" -> {
          if (!value.isEmpty()) {
            if (inSpecific) specificRules.add(new Rule(value, true));
            else if (inWildcard) wildcardRules.add(new Rule(value, true));
          }
        }
        case "crawl-delay" -> {
          try {
            long delayMs = (long) (Double.parseDouble(value) * 1000);
            if (inSpecific) specificDelay = delayMs;
            else if (inWildcard) wildcardDelay = delayMs;
          } catch (NumberFormatException ignored) {
          }
        }
        default -> {}
      }
    }

    if (!specificRules.isEmpty() || specificDelay != null) {
      return new RobotsRules(specificRules, specificDelay);
    }
    return new RobotsRules(wildcardRules, wildcardDelay);
  }

  public boolean isAllowed(String path) {
    String normalized = (path == null || path.isEmpty()) ? "/" : path;
    Rule bestMatch = null;
    for (Rule rule : rules) {
      if (normalized.startsWith(rule.pathPrefix())) {
        if (bestMatch == null
            || rule.pathPrefix().length() > bestMatch.pathPrefix().length()
            || (rule.pathPrefix().length() == bestMatch.pathPrefix().length() && rule.allowed())) {
          bestMatch = rule;
        }
      }
    }
    return bestMatch == null || bestMatch.allowed();
  }

  public OptionalLong crawlDelayMs() {
    return crawlDelayMs == null ? OptionalLong.empty() : OptionalLong.of(crawlDelayMs);
  }
}
