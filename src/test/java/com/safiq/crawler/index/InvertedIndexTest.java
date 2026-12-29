package com.safiq.crawler.index;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class InvertedIndexTest {

  @Test
  void indexesTermsAndFiltersStopwords() {
    InvertedIndex index = new InvertedIndex();
    int count = index.indexDocument("http://example.test/a", "The Java Virtual Threads Guide");
    index.indexDocument("http://example.test/b", "Virtual concurrency in Java 21");

    assertThat(count).isEqualTo(4);
    assertThat(index.search("virtual"))
        .containsExactly("http://example.test/a", "http://example.test/b");
    assertThat(index.search("the")).isEmpty();
  }
}
