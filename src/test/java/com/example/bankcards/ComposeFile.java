package com.example.bankcards;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Reads the composed stack's file, so the tests run on the very images the stack runs. */
final class ComposeFile {

  private static final Path PATH = Path.of("docker-compose.yml");

  private ComposeFile() {}

  /** The image of a service, as written in the file, with its tag and digest. */
  static String image(String service) {
    if (read().get("services") instanceof Map<?, ?> services
        && services.get(service) instanceof Map<?, ?> definition
        && definition.get("image") instanceof String image) {
      return image;
    }
    throw new IllegalStateException(PATH + " defines no image for the service " + service);
  }

  private static Map<?, ?> read() {
    try (Reader reader = Files.newBufferedReader(PATH)) {
      if (new Yaml(new SafeConstructor(new LoaderOptions())).load(reader)
          instanceof Map<?, ?> file) {
        return file;
      }
      throw new IllegalStateException(PATH + " is not a YAML mapping");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
