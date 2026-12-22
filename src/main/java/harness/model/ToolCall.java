package harness.model;

import com.fasterxml.jackson.databind.JsonNode;

/** The model asks us to run a tool: which one, and with which arguments (a JSON object). */
public record ToolCall(String id, String name, JsonNode args) {}
