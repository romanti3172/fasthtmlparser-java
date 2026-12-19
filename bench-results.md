every scraper returns the same records

Java 21.0.13 (OpenJDK 64-Bit Server VM); median time per call

Parse a page:

| Page | fasthtmlparser | jsoup | HtmlCleaner | validator.nu (DOM) | Jericho |
|---|---:|---:|---:|---:|---:|
| quotes, 11 KB | 20 μs | 132 μs | 940 μs | 1.03 ms | 105 μs |
| laptops, 38 KB | 62 μs | 474 μs | 3.00 ms | 3.11 ms | 419 μs |
| books, 51 KB | 73 μs | 496 μs | 3.83 ms | 3.88 ms | 387 μs |
| books x10, 510 KB | 677 μs | 5.22 ms | 36.08 ms | 37.01 ms | 3.90 ms |
| books without </li> </p> | 69 μs | 466 μs | 4.03 ms | 3.74 ms | 372 μs |

Scrape a page (parse + extract the records):

| Task | Time |
|---|---:|
| books, fasthtmlparser find | 96 μs |
| books, fasthtmlparser CSS | 107 μs |
| books, fasthtmlparser XPath | 118 μs |
| books, jsoup CSS | 707 μs |
| books, jsoup XPath | 49.10 ms |
| books, jsoup + javax.xml XPath | 11.90 ms |
| books, HtmlCleaner | 3.88 ms |
| quotes, fasthtmlparser find | 33 μs |
| quotes, fasthtmlparser CSS | 35 μs |
| quotes, jsoup CSS | 195 μs |

HTML to Markdown (`mvn -q compile exec:java -Dexec.mainClass=bench.MarkdownBench`), parse + convert:

Java 21.0.13 (OpenJDK 64-Bit Server VM); median time per call (parse + convert), and the memory allocated per call

| Page | fasthtmlparser | memory | flexmark-html2md | memory | CopyDown (jsoup) | memory |
|---|---:|---:|---:|---:|---:|---:|
| quotes, 11 KB | 79 μs | 53 KB | 1.04 ms | 400 KB | 3.27 ms | 3.9 MB |
| tables, 22 KB | 90 μs | 66 KB | 1.31 ms | 749 KB | 4.05 ms | 5.8 MB |
| laptops, 38 KB | 146 μs | 103 KB | 1.86 ms | 918 KB | 6.00 ms | 7.8 MB |
| books, 51 KB | 227 μs | 128 KB | 3.58 ms | 1.4 MB | 16.32 ms | 10.7 MB |
| books x10, 510 KB | 2.27 ms | 1.2 MB | 36.75 ms | 13.5 MB | 731.87 ms | 192.8 MB |

HTML sanitizer (`mvn -q compile exec:java -Dexec.mainClass=bench.SanitizeBench`), parse + sanitize:

Java 21.0.13 (OpenJDK 64-Bit Server VM); median time per call (parse + sanitize), and the memory allocated per call

| Page | fasthtmlparser | memory | OWASP sanitizer | memory | jsoup clean | memory |
|---|---:|---:|---:|---:|---:|---:|
| quotes, 11 KB | 103 μs | 72 KB | 320 μs | 239 KB | 743 μs | 328 KB |
| tables, 22 KB | 143 μs | 71 KB | 492 μs | 432 KB | 1.01 ms | 399 KB |
| laptops, 38 KB | 225 μs | 145 KB | 686 μs | 682 KB | 1.70 ms | 674 KB |
| books, 51 KB | 338 μs | 173 KB | 894 μs | 614 KB | 2.19 ms | 849 KB |
| books x10, 510 KB | 3.31 ms | 1.6 MB | 8.72 ms | 6.0 MB | 20.82 ms | 8.1 MB |

JSON-LD (`mvn -q compile exec:java -Dexec.mainClass=bench.JsonLdBench -Dpages=...`), HTML to the JSON of its blocks
(pages of the .NET benchmarks/local folder, third-party, not in the repository):

Java 21.0.13 (OpenJDK 64-Bit Server VM); median time per call (HTML to the JSON of its blocks), and the memory allocated per call

| Page | fasthtmlparser | memory | jsoup + Jackson | memory | regex + Jackson | memory |
|---|---:|---:|---:|---:|---:|---:|
| bbc, 375 KB | 644 μs | 115 KB | 5.97 ms | 2.2 MB | 3.58 ms | 4 KB |
| engadget, 342 KB | 585 μs | 211 KB | 6.05 ms | 1.1 MB | 3.22 ms | 54 KB |
| guardian-1, 1134 KB | 1.81 ms | 95 KB | 12.05 ms | 8.8 MB | 9.90 ms | 8 KB |
| nike, 797 KB | 1.61 ms | 315 KB | 10.90 ms | 5.9 MB | 7.44 ms | 123 KB |
| nytimes-5, 923 KB | 1.53 ms | 130 KB | 10.30 ms | 10.0 MB | 8.62 ms | 44 KB |
| schema-org-context-object, 449 KB | 794 μs | 319 KB | 5.76 ms | 4.9 MB | 4.30 ms | 174 KB |
| theverge, 208 KB | 368 μs | 177 KB | 4.02 ms | 1.8 MB | 2.06 ms | 82 KB |
| wikipedia-2, 1016 KB | 2.16 ms | 717 KB | 22.40 ms | 4.3 MB | 9.18 ms | 7 KB |
| wikipedia-jsonld, 172 KB | 458 μs | 133 KB | 4.55 ms | 824 KB | 1.60 ms | 4 KB |

Article (`mvn -q compile exec:java -Dexec.mainClass=bench.ReadabilityBench`, the test pages of Mozilla Readability in
`FHP_READABILITY_PAGES`), parse + article against Readability4J 1.0.8 (Readability.js ported to Kotlin on jsoup).
Readability4J finds no article on `mercurial`. Crux 5 is left out: it reads the metadata of a page but no longer
extracts the article.

Java 21.0.13 (OpenJDK 64-Bit Server VM); median time per call (parse + article), and the memory allocated per call

| Page | fasthtmlparser | memory | Readability4J | memory |
|---|---:|---:|---:|---:|
| all 130 pages, 24.4 MB | 239.19 ms | 83.8 MB | 2578.92 ms | 901.8 MB |
| wikipedia, 238 KB | 5.42 ms | 2.7 MB | 61.58 ms | 19.2 MB |
| nytimes-1, 301 KB | 2.12 ms | 1.0 MB | 26.36 ms | 7.2 MB |
| medium-1, 116 KB | 1.65 ms | 612 KB | 26.38 ms | 7.2 MB |
| bbc-1, 257 KB | 1.71 ms | 654 KB | 20.40 ms | 6.0 MB |
| ars-1, 54 KB | 620 μs | 282 KB | 7.14 ms | 1.6 MB |

all 130 pages: fasthtmlparser parse only 47.73 ms, parse + isProbablyReadable() 56.97 ms (121 readable)
