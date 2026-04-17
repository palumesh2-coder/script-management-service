package com.mastercard.mfn.service;

import com.mastercard.mfn.request.ChatRequest;
import com.mastercard.mfn.request.CreateObjectRequestPayload;
import com.mastercard.mfn.response.ChatResponse;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ChatService {

    Flux<String> getChatResponseWithTools(String systemPrompt, String userInput);

    Mono<ChatResponse>  process(ChatRequest userInput);

    String generateSql(String systemPrompt, String userInput);

    Mono<String> executeWithTool(String systemPrompt, CreateObjectRequestPayload request);

    Mono<String> executeFullFlow(CreateObjectRequestPayload request);

    /**
     * Streams step-by-step execution progress (newline-delimited messages) for UI.
     */
    Flux<String> executeFullFlowProgress(CreateObjectRequestPayload request);
}
