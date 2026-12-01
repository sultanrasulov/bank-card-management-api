package com.example.bankcards.config;

/** A secret setting, whose value never appears in a log line or a dump of the configuration. */
record Secret(String value) {

  // Public, so the binder turns a setting's text into a Secret through this constructor.
  public Secret {}

  @Override
  public String toString() {
    return "Secret[hidden]";
  }
}
