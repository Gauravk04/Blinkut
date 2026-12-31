package com.blinkut.ops;

import tools.jackson.databind.JsonNode;

/** One tool call behind an answer, so the reader can check it. */
public record Evidence(String tool, JsonNode arguments, JsonNode result) {}
