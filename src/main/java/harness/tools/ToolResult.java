package harness.tools;

/** What goes back to the model. invalid = we refused to run it (bad arguments), error = it ran and failed. */
public record ToolResult(String text, boolean error, boolean invalid) {
    static ToolResult ok(String text) { return new ToolResult(text, false, false); }
    static ToolResult failed(String text) { return new ToolResult("ERROR: " + text, true, false); }
    static ToolResult invalid(String text) { return new ToolResult("ERROR (invalid call): " + text, true, true); }
}
