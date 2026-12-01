package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class ProjectFilesTest {

  private static final Set<String> SKIPPED_DIRECTORIES = Set.of(".git", "target");

  @Test
  @Tag("R24")
  void treeHoldsNoStarterNotes() throws IOException {
    Path root = Path.of("").toAbsolutePath();
    List<Path> notes = new ArrayList<>();

    Files.walkFileTree(
        root,
        new SimpleFileVisitor<>() {
          @Override
          public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
            return SKIPPED_DIRECTORIES.contains(String.valueOf(directory.getFileName()))
                ? FileVisitResult.SKIP_SUBTREE
                : FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
            String name = String.valueOf(file.getFileName());
            if (name.startsWith("README_") && name.endsWith(".md")) {
              notes.add(root.relativize(file));
            }
            return FileVisitResult.CONTINUE;
          }
        });

    assertThat(notes).isEmpty();
  }
}
