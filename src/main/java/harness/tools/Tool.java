package harness.tools;

import com.fasterxml.jackson.databind.JsonNode;
import harness.sandbox.Workspace;

/** One thing the model may ask us to do. */
public interface Tool {
    String name();

    /** Told to the model: what the tool does, when to use it, what the arguments look like. */
    String description();

    /** JSON schema of the arguments (type, properties with descriptions, required). */
    JsonNode schema();

    /** Runs it. Throwing is fine: the registry turns exceptions into an error result. */
    String run(JsonNode args, Workspace ws) throws Exception;
}
