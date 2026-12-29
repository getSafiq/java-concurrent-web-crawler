# Java 21 Concurrent Web Crawler

[![CI](https://github.com/getSafiq/java-concurrent-web-crawler/actions/workflows/ci.yml/badge.svg)](https://github.com/getSafiq/java-concurrent-web-crawler/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Java 21](https://img.shields.io/badge/Java-21-orange.svg)](https://adoptium.net/)

A lightweight, high-throughput concurrent web crawler written in pure **Java 21** using **Virtual Threads** (`Executors.newVirtualThreadPerTaskExecutor()`), featuring automatic `robots.txt` parsing and caching, per-host politeness rate limiting, configurable depth and page budgets, a thread-safe in-memory inverted search index, and structured JSON / NDJSON / CSV export.

---

## Why / Benefits

- **Effortless high concurrency with Project Loom**: Java 21 virtual threads handle blocking HTTP I/O cleanly without reactive callback complexity or oversized platform thread pools, bounded by a `Semaphore` to protect downstream targets.
- **Polite by default**: Automatically fetches and caches `robots.txt` per origin, honors `Allow`/`Disallow` longest-prefix precedence and `Crawl-delay`, and serializes per-host request spacing via `HostRateLimiter`.
- **Search-ready output**: Builds an in-memory `InvertedIndex` while crawling and exports both page metadata and term-to-URL mappings to JSON, NDJSON, or CSV.

## Use Cases

- **Documentation & site search indexing** for internal portals, knowledge bases, or static sites.
- **SEO & broken-link auditing** with depth bounds, status codes, titles, meta descriptions, and outbound link counts.
- **Data ingestion pipelines** feeding RAG / LLM document stores via NDJSON or JSON exports.

## Who It's For

- **Backend & data engineers** who need a fast, self-contained, dependency-minimal crawler in Java 21.
- **Java developers** exploring real-world Virtual Threads, `java.net.http.HttpClient`, and structured concurrency patterns.

## Features

- Java 21 Virtual Thread execution with bounded concurrency (`Semaphore`)
- `robots.txt` parser supporting `User-agent`, `Disallow`, `Allow` (longest-prefix match), and `Crawl-delay`
- Per-host politeness rate limiter (`ReentrantLock` per host—virtual-thread friendly, zero pinning)
- URL normalization, concurrent visited-set deduplication, same-domain restriction, `maxDepth`, and `maxPages`
- Thread-safe `InvertedIndex` with stopword filtering and deterministic sorted snapshots
- CLI & embeddable library with JSON, NDJSON, and CSV exporters
- Shaded executable JAR + minimal Alpine Docker image

## Architecture

```mermaid
flowchart LR
    CLI[CrawlerCli / Config] --> Engine[VirtualThreadWebCrawler]
    Engine -->|Per-URL Virtual Thread| Sem[Concurrency Semaphore]
    Sem --> Robots[RobotsTxtManager + Cache]
    Robots --> Rate[HostRateLimiter]
    Rate --> HTTP[Java HttpClient]
    HTTP --> Parse[Jsoup HTML Parser]
    Parse -->|New Links depth+1| Engine
    Parse --> Idx[InvertedIndex]
    Engine --> Exp[CrawlExporter: JSON / NDJSON / CSV]
```

## Tech Stack

| Component | Technology |
| --- | --- |
| Language & Concurrency | Java 21, Virtual Threads, `java.net.http.HttpClient` |
| HTML Parsing | Jsoup 1.18 |
| Serialization | Jackson 2.18 (JSON / NDJSON) + RFC-4180 CSV |
| Logging | SLF4J + Logback (structured key=value console output) |
| Testing | JUnit 5, AssertJ, JDK `HttpServer` (deterministic local integration tests) |
| Formatting & CI | Spotless (Google Java Format), Maven Wrapper (`mvnw`), GitHub Actions |

## Quick Start

### Local CLI

```bash
git clone https://github.com/getSafiq/java-concurrent-web-crawler.git
cd java-concurrent-web-crawler
./mvnw package -DskipTests
java -jar target/crawler.jar \
  --url https://example.com \
  --max-depth 2 \
  --max-pages 50 \
  --concurrency 16 \
  --delay-ms 250 \
  --format json \
  --output crawl-export.json
```

### Docker

```bash
docker build -t java-concurrent-web-crawler .
docker run --rm -v "$PWD/out:/out" java-concurrent-web-crawler \
  --url https://example.com --max-depth 1 --output /out/export.json
```

## Configuration

Every CLI option can also be supplied via environment variables:

| Environment Variable | CLI Flag | Default | Description |
| --- | --- | --- | --- |
| `CRAWL_SEED_URL` | `--url` | *(required)* | Starting URL |
| `CRAWL_MAX_DEPTH` | `--max-depth` | `2` | Maximum link depth from seed |
| `CRAWL_MAX_PAGES` | `--max-pages` | `100` | Maximum total pages to schedule |
| `CRAWL_MAX_CONCURRENCY` | `--concurrency` | `16` | Max simultaneous virtual-thread fetches |
| `CRAWL_POLITENESS_DELAY_MS` | `--delay-ms` | `200` | Minimum delay between requests to the same host |
| `CRAWL_TIMEOUT_MS` | — | `10000` | HTTP connect & request timeout (ms) |
| `CRAWL_SAME_DOMAIN_ONLY` | — | `true` | Restrict crawl to the seed URL's host |
| `CRAWL_OUTPUT_FORMAT` | `--format` | `json` | Export format: `json`, `ndjson`, or `csv` |
| `CRAWL_OUTPUT_PATH` | `--output` | `crawl-export.json` | Output file destination |

## Testing

```bash
./mvnw spotless:check test
```

- `RobotsRulesTest`: Verifies `Disallow`/`Allow` longest-prefix precedence and `Crawl-delay` parsing.
- `InvertedIndexTest`: Verifies tokenization, stopword filtering, and term lookup.
- `VirtualThreadWebCrawlerIntegrationTest`: Spins up a local JDK `HttpServer` with a `robots.txt` and multi-level link graph, verifying concurrent crawling, robots exclusion, depth limits, inverted index generation, and JSON/CSV export.

## Project Structure

```text
src/
├── main/java/com/safiq/crawler/
│   ├── CrawlerCli.java          # CLI entry point
│   ├── config/CrawlerConfig.java
│   ├── engine/VirtualThreadWebCrawler.java
│   ├── robots/                  # RobotsRules, RobotsTxtManager
│   ├── politeness/              # HostRateLimiter
│   ├── index/                   # InvertedIndex
│   ├── export/                  # CrawlExporter (JSON / NDJSON / CSV)
│   └── model/                   # CrawledPage, CrawlResult
└── test/java/com/safiq/crawler/
    ├── robots/RobotsRulesTest.java
    ├── index/InvertedIndexTest.java
    └── engine/VirtualThreadWebCrawlerIntegrationTest.java
```

## Roadmap

- [ ] `sitemap.xml` discovery and seeding
- [ ] Optional SQLite / Lucene persistent index backend
- [ ] Retry with exponential backoff on HTTP 429 / 503 responses
- [ ] Content-hash deduplication to skip near-duplicate pages

## Contributing

Contributions are warmly welcome! Whether you want to add `sitemap.xml` support, improve retry logic, or benchmark throughput, jump right in:

1. Read [CONTRIBUTING.md](CONTRIBUTING.md) and [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
2. Browse [`good first issue`](https://github.com/getSafiq/java-concurrent-web-crawler/labels/good%20first%20issue) issues.
3. Fork, branch, run `./mvnw spotless:check test`, and open a Pull Request.

## License

MIT License — see [LICENSE](LICENSE).

## Author

**MD. Safiqul Islam Sumon**
- GitHub: [@getSafiq](https://github.com/getSafiq)
- LinkedIn: [linkedin.com/in/safiqul-islam-sumon](https://www.linkedin.com/in/safiqul-islam-sumon/)
