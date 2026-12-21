package com.travelmind.ai;

/** A chat model behind one small interface, so the provider can be swapped by configuration. */
public interface LlmClient {
    String name();

    boolean isConfigured();

    /** Sends a system prompt and a user prompt. When json is true the model is asked to reply with JSON only. */
    String complete(String system, String user, boolean json);
}
