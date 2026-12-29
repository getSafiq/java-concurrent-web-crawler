package com.safiq.crawler.index;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public class InvertedIndex {

  private static final Pattern NON_WORD = Pattern.compile("[^a-z0-9]+");
  private static final Set<String> STOPWORDS =
      Set.of(
          "the", "and", "for", "that", "with", "this", "from", "are", "was", "were", "have", "has",
          "had", "not", "but", "you", "your", "into", "about", "more", "can", "will");

  private final ConcurrentHashMap<String, Set<String>> index = new ConcurrentHashMap<>();

  public int indexDocument(String url, String text) {
    if (text == null || text.isBlank()) {
      return 0;
    }
    String[] tokens = NON_WORD.split(text.toLowerCase(Locale.ROOT));
    int words = 0;
    for (String token : tokens) {
      if (token.length() < 3 || STOPWORDS.contains(token)) {
        continue;
      }
      words++;
      index.computeIfAbsent(token, k -> ConcurrentHashMap.newKeySet()).add(url);
    }
    return words;
  }

  public List<String> search(String term) {
    if (term == null || term.isBlank()) {
      return List.of();
    }
    Set<String> urls = index.get(term.toLowerCase(Locale.ROOT).trim());
    if (urls == null) {
      return List.of();
    }
    List<String> sorted = new ArrayList<>(urls);
    Collections.sort(sorted);
    return sorted;
  }

  public Map<String, List<String>> snapshot() {
    Map<String, List<String>> result = new TreeMap<>();
    for (var entry : index.entrySet()) {
      List<String> urls = new ArrayList<>(entry.getValue());
      Collections.sort(urls);
      result.put(entry.getKey(), urls);
    }
    return result;
  }
}
