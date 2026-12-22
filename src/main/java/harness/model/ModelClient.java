package harness.model;

import java.util.List;

/** One interface, many backends: send the conversation + tool list, get one reply. */
public interface ModelClient {
    Reply chat(List<Message> messages, List<ToolSpec> tools, StreamListener listener) throws ModelException;
}
