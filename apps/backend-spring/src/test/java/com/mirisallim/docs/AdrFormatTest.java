package com.mirisallim.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class AdrFormatTest {

  private static final Path ADR_DIR = Path.of("../../docs/adr");
  private static final String TEMPLATE = "0000-template.md";
  private static final Pattern FILE_NAME = Pattern.compile("(\\d{4})-[a-z0-9]+(-[a-z0-9]+)*\\.md");
  private static final List<String> HEADINGS =
      List.of("## 상태", "## 배경", "## 결정", "## 검토한 대안", "## 결과");
  private static final Pattern STATUS = Pattern.compile("^(제안됨|승인됨|폐기됨\\(\\d{4}로 대체\\))");
  private static final int MAX_LINES = 30;

  @Test
  void adrFilesFollowTemplate() throws IOException {
    for (Path adr : adrs()) {
      List<String> lines = Files.readAllLines(adr, StandardCharsets.UTF_8);
      String name = adr.getFileName().toString();

      assertThat(lines).as("%s headings", name).containsAll(HEADINGS);
      assertThat(statusOf(lines)).as("%s status", name).containsPattern(STATUS);
      assertThat(lines).as("%s line count", name).hasSizeLessThanOrEqualTo(MAX_LINES);
    }
  }

  @Test
  void adrNumbersAreContiguousFromOne() throws IOException {
    List<Integer> numbers = adrs().stream().map(AdrFormatTest::numberOf).sorted().toList();

    assertThat(numbers).isEqualTo(IntStream.rangeClosed(1, numbers.size()).boxed().toList());
  }

  @Test
  void readmeIndexListsEveryAdr() throws IOException {
    String readme = Files.readString(ADR_DIR.resolve("README.md"), StandardCharsets.UTF_8);

    for (Path adr : adrs()) {
      assertThat(readme).as("README index").contains(adr.getFileName().toString());
    }
  }

  private static List<Path> adrs() throws IOException {
    List<Path> markdown;
    try (Stream<Path> files = Files.list(ADR_DIR)) {
      markdown =
          files
              .filter(path -> path.getFileName().toString().endsWith(".md"))
              .filter(path -> !path.getFileName().toString().equals("README.md"))
              .sorted()
              .toList();
    }
    assertThat(markdown)
        .as("every ADR file is named NNNN-kebab-title.md")
        .allSatisfy(path -> assertThat(path.getFileName().toString()).matches(FILE_NAME));
    List<Path> records =
        markdown.stream().filter(path -> !path.getFileName().toString().equals(TEMPLATE)).toList();
    assertThat(records).as("ADR files in %s", ADR_DIR).isNotEmpty();
    return records;
  }

  private static String statusOf(List<String> lines) {
    return lines.stream()
        .dropWhile(line -> !line.equals("## 상태"))
        .skip(1)
        .filter(line -> !line.isBlank())
        .findFirst()
        .orElse("");
  }

  private static int numberOf(Path adr) {
    var matcher = FILE_NAME.matcher(adr.getFileName().toString());
    assertThat(matcher.matches()).isTrue();
    return Integer.parseInt(matcher.group(1));
  }
}
