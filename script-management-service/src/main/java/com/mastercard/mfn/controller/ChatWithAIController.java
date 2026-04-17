package com.mastercard.mfn.controller;

import com.mastercard.mfn.configuration.logging.CommonLogger;
import com.mastercard.mfn.configuration.logging.CommonLoggerFactory;
import com.mastercard.mfn.request.ChatRequest;
import com.mastercard.mfn.request.CreateObjectRequestPayload;
import com.mastercard.mfn.service.ChatService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.Map;

/**
 * Controller for AI chat with MCP tool integration.
 * The AI agent automatically discovers and calls MCP tools when appropriate.
 */
@RestController
@RequestMapping("/api")
public class ChatWithAIController {

    private static final CommonLogger LOGGER =
            CommonLoggerFactory.getLogger(ChatWithAIController.class);

    private final ChatService chatService;

    public ChatWithAIController(ChatService chatService) {
        this.chatService = chatService;
    }

    /**
     * Enhanced AI chat with MCP tool integration
     * Flow:
     * 1. User asks AI to create a script -> AI generates preview (no DB save)
     * 2. User validates and provides metadata -> AI calls MCP tool to save to DB
     */
    @PostMapping(value = "/chat")
    public Mono<ResponseEntity<?>> chatWithAiAndTools(@RequestBody ChatRequest request) {

        return chatService.process(request)
                .map(response -> {

                    if (response == null) {
                        return ResponseEntity.internalServerError()
                                .body("Empty response from service");
                    }

                    // ✅ DOWNLOAD FLOW
                    if ("DOWNLOAD".equalsIgnoreCase(response.getType())) {

                        byte[] bytes = (byte[]) response.getData();

                        String fileName = buildDownloadFileNameFromPrompt(request.getPrompt());

                        return ResponseEntity.ok()
                                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                                .header(HttpHeaders.CONTENT_DISPOSITION,
                                        "attachment; filename=\"" + fileName + "\"")
                                .header(HttpHeaders.CONTENT_LENGTH, String.valueOf(bytes.length))
                                .body(bytes);
                    }

                    // ✅ PREVIEW FLOW
                    if ("PREVIEW".equalsIgnoreCase(response.getType())) {

                        String sql = String.valueOf(response.getData());

                        return ResponseEntity.ok()
                                .contentType(MediaType.TEXT_PLAIN)
                                .body(sql);
                    }

                    // ⚠️ Fallback (unknown type)
                    return ResponseEntity.badRequest()
                            .body("Unsupported response type: " + response.getType());
                });
    }

    private String buildDownloadFileNameFromPrompt(String prompt) {
        // Default if parsing fails
        String featureId = extract(prompt, "feature");
        String storyId = extract(prompt, "story");
        String schemaName = extract(prompt, "schema");
        String scriptType = extract(prompt, "scriptType"); // optional

        // Defaults
        if (featureId == null || featureId.isBlank()) featureId = "feature";
        if (storyId == null || storyId.isBlank()) storyId = "story";
        if (schemaName == null || schemaName.isBlank()) schemaName = "schema";
        if (scriptType == null || scriptType.isBlank()) scriptType = "ddl";

        // Build filename
        String fileName = featureId + "_" + storyId + "-" + schemaName + "_" + scriptType + ".sql";

        // Sanitize (avoid invalid chars)
        return fileName.replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    private String extract(String prompt, String key) {

        if (prompt == null) return null;

        String pattern;

        switch (key.toLowerCase()) {

            case "schema":
                pattern = "(?i)\\b(schema|schemaname)\\b\\s*[:=]?\\s*([A-Za-z0-9_]+)";
                break;

            case "feature":
                pattern = "(?i)\\b(feature|featureid)\\b\\s*[:=]?\\s*([A-Za-z0-9_]+)";
                break;

            case "story":
                pattern = "(?i)\\b(story|storyid)\\b\\s*[:=]?\\s*([A-Za-z0-9_]+)";
                break;

            case "scripttype":
                pattern = "(?i)\\b(scriptType|type)\\b\\s*[:=]?\\s*(DDL|DML)";
                break;

            default:
                pattern = "(?i)\\b" + key + "\\b\\s*[:=]?\\s*([A-Za-z0-9_]+)";
        }

        var m = java.util.regex.Pattern.compile(pattern).matcher(prompt);
        return m.find() ? m.group(2) : null;
    }

    @PostMapping(value = "/execute/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> executeScriptStream(@RequestBody CreateObjectRequestPayload request) {
        LOGGER.info("Executing DB script with progress stream: " + request);
        return chatService.executeFullFlowProgress(request);
    }
}
