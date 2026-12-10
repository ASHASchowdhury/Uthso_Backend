package com.Digi_Med.Hospital.Management.client;

/**
 * Chat model hosted on the hospital's own servers (OpenAI-compatible API, e.g. vLLM or Ollama).
 * Callers must pass tokenised text only: no names, MRNs, NIDs or phone numbers.
 * Throws AssistantUnavailableException when the model cannot be reached.
 */
public interface LanguageModelClient {

    String complete(String systemPrompt, String userPrompt);
}
