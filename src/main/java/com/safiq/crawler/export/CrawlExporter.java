package com.safiq.crawler.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.safiq.crawler.model.CrawlResult;
import com.safiq.crawler.model.CrawledPage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class CrawlExporter {

  private final ObjectMapper mapper;

  public CrawlExporter() {
    this.mapper =
        new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(SerializationFeature.INDENT_OUTPUT);
  }

  public void export(CrawlResult result, String format, Path outputPath) throws IOException {
    if (outputPath.getParent() != null) {
      Files.createDirectories(outputPath.getParent());
    }
    String fmt = format == null ? "json" : format.trim().toLowerCase();
    switch (fmt) {
      case "json" -> mapper.writeValue(outputPath.toFile(), result);
      case "ndjson" -> {
        StringBuilder sb = new StringBuilder();
        ObjectMapper compact =
            new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        for (CrawledPage page : result.pages()) {
          sb.append(compact.writeValueAsString(page)).append('\n');
        }
        Files.writeString(outputPath, sb.toString());
      }
      case "csv" -> {
        StringBuilder sb = new StringBuilder();
        sb.append("url,depth,status_code,title,word_count,outbound_links,fetch_duration_ms\n");
        for (CrawledPage p : result.pages()) {
          sb.append(csvEscape(p.url()))
              .append(',')
              .append(p.depth())
              .append(',')
              .append(p.statusCode())
              .append(',')
              .append(csvEscape(p.title()))
              .append(',')
              .append(p.wordCount())
              .append(',')
              .append(p.outboundLinks().size())
              .append(',')
              .append(p.fetchDurationMs())
              .append('\n');
        }
        Files.writeString(outputPath, sb.toString());
      }
      default -> throw new IllegalArgumentException("Unsupported export format: " + format);
    }
  }

  private static String csvEscape(String val) {
    if (val == null) return "";
    if (val.contains(",") || val.contains("\"") || val.contains("\n")) {
      return "\"" + val.replace("\"", "\"\"") + "\"";
    }
    return val;
  }
}
