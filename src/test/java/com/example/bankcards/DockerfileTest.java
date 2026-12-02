package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class DockerfileTest {

  // A full version tag for a reader, without the Alpine release, which Dependabot would never move,
  // next to the digest that makes a build repeatable.
  private static final String PINNED =
      "eclipse-temurin:21\\.[0-9._]+-(jdk|jre)-alpine@sha256:[0-9a-f]{64}";

  @Test
  void everyBaseImageIsPinnedByItsFullVersionAndDigest() throws IOException {
    List<String> images =
        Files.readAllLines(Path.of("Dockerfile")).stream()
            .filter(line -> line.startsWith("FROM "))
            .map(line -> line.substring("FROM ".length()).strip().replaceFirst("\\s.*", ""))
            .toList();

    assertThat(images).hasSize(2).allSatisfy(image -> assertThat(image).matches(PINNED));
  }
}
