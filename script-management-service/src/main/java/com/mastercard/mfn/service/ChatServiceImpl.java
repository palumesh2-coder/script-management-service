package com.mastercard.mfn.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mastercard.mfn.configuration.logging.CommonLogger;
import com.mastercard.mfn.configuration.logging.CommonLoggerFactory;
import com.mastercard.mfn.request.ChatRequest;
import com.mastercard.mfn.request.CreateObjectRequestPayload;
import com.mastercard.mfn.request.DownloadRequestPayload;
import com.mastercard.mfn.response.ChatResponse;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ChatService implementation with MCP tool support.
 * Spring AI MCP Server exposes @Tool methods; when tool-calling is enabled,
 * the model can invoke those tools.
 */
@Service
@Primary
public class ChatServiceImpl implements ChatService {

    private static final CommonLogger LOGGER =
            CommonLoggerFactory.getLogger(ChatServiceImpl.class);

    private final ChatClient chatClient;
    private final ObjectCreationService objectCreationService;

    public ChatServiceImpl(ChatClient.Builder builder, ObjectCreationService objectCreationService) {
        this.chatClient = builder.build();
        this.objectCreationService = objectCreationService;
    }

    public String generateSql(String systemPrompt, String userPrompt) {
        return chatClient.prompt()
                .system(systemPrompt)
                .user(userPrompt).call()
                .content();
    }

    @Override
    public Flux<String> getChatResponseWithTools(String systemPrompt, String userInput) {
        LOGGER.info("Getting chat response with MCP tools enabled");

        // Spring AI will expose server-side @Tool tools to the model.
        return chatClient
                .prompt()
                .system(systemPrompt)
                .user(userInput)
                .stream()
                .content()
                .doOnNext(chunk -> LOGGER.debug("AI response chunk: " + chunk))
                .doOnError(error -> LOGGER.error("Error in AI response: " + error.getMessage()));
    }

    /**
     * Calls the MCP tool {@code createDbObject} explicitly using the provided request payload.
     * <p>
     * Key point: tool arguments must be passed as structured data, not as a formatted string.
     * Your MCP tool signature is:
     * createDbObject(CreateObjectRequestPayload requestPayload)
     * so we pass a JSON object with a single top-level field named "requestPayload".
     */
    public Mono<String> executeWithTool(String systemPrompt, CreateObjectRequestPayload requestPayload) {

        Map<String, Object> toolArgs = new LinkedHashMap<>();
        toolArgs.put("schemaName", requestPayload.getSchemaName());
        toolArgs.put("featureId", requestPayload.getFeatureId());
        toolArgs.put("storyId", requestPayload.getStoryId());
        toolArgs.put("scriptType", requestPayload.getScriptType());
        toolArgs.put("userId", requestPayload.getUserId());
        toolArgs.put("ddlSqlScript", requestPayload.getDdlSqlScript());

        LOGGER.info("Calling MCP tool createDbObject with payload: " + requestPayload);

        return Mono.fromCallable(() ->
                        chatClient.prompt()
                                .system(systemPrompt)
                                .user("""
                                        Call the tool createDbObject with EXACTLY the following JSON.
                                        Do NOT modify anything.
                                        {
                                          "schemaName": "%s",
                                          "featureId": "%s",
                                          "storyId": "%s",
                                          "scriptType": "%s",
                                          "userId": "%s",
                                          "ddlSqlScript": "%s"
                                        }
                                        """.formatted(
                                        requestPayload.getSchemaName(),
                                        requestPayload.getFeatureId(),
                                        requestPayload.getStoryId(),
                                        requestPayload.getScriptType(),
                                        requestPayload.getUserId(),
                                        requestPayload.getDdlSqlScript()
                                ))
                                .toolNames("createDbObject")
                                .toolContext(toolArgs)
                                .call()
                                .content()
                ).subscribeOn(Schedulers.boundedElastic())  // avoid blocking issue
                .onErrorResume(e -> {
                    LOGGER.error("Error during MCP tool execution: " + e.getMessage());
                    return Mono.just("{\"status\":\"error\",\"message\":\"" + e.getMessage() + "\"}");
                });
    }


    private Mono<String> validationStep(CreateObjectRequestPayload request) {

        return Mono.fromCallable(() -> {
            if (request == null) {
                throw new RuntimeException("Request body is required");
            }
            if (request.getSchemaName() == null || request.getSchemaName().isBlank()) {
                throw new RuntimeException("Schema name is required");
            }
            if (request.getFeatureId() == null || request.getFeatureId().isBlank()) {
                throw new RuntimeException("Feature Id is required");
            }
            if (request.getStoryId() == null || request.getStoryId().isBlank()) {
                throw new RuntimeException("Story Id is required");
            }
            return "Validation successful";
        });
    }


    public Flux<String> executeFullFlowProgress(CreateObjectRequestPayload request) {

        return Flux.defer(() -> {

            StringBuilder steps = new StringBuilder();

            String schema = request.getSchemaName();
            String featureId = request.getFeatureId();
            String storyId = request.getStoryId();
            String scriptType = request.getScriptType() != null ? request.getScriptType().name() : null;

            String fileName = (featureId == null || storyId == null || schema == null || scriptType == null)
                    ? "(unknown)"
                    : featureId + "_" + storyId + "_" + schema + "_" + scriptType + ".sql";

// STEP 1
            Mono<String> step1Validation = validationStep(request)
                    .doOnSubscribe(s -> steps.append("Step 1: Validation -> START\n"))
                    .doOnSuccess(v -> steps.append("Step 1: Validation -> SUCCESS\n"))
                    .doOnError(e -> steps.append("Step 1: Validation -> FAILED: ")
                            .append(extractClientFriendlyError(e)).append("\n"))
                    .cache();

            // If DML: do not perform Data Modeling / DB Execution / File Creation steps.
            if (request.getScriptType() == CreateObjectRequestPayload.ScriptTypeEnum.DML) {

                Mono<String> dmlExecution = step1Validation.then(
                                Mono.fromCallable(() -> objectCreationService.createNewObject(request))
                                        .subscribeOn(Schedulers.boundedElastic())
                                        .flatMap(m -> m)
                                        .doOnSubscribe(s -> steps.append("Step 2: DML Execution -> START\n"))
                                        .doOnSuccess(v -> steps.append("Step 2: DML Execution -> SUCCESS\n"))
                                        .doOnError(e -> steps.append("Step 2: DML Execution -> FAILED: ")
                                                .append(extractClientFriendlyError(e)).append("\n"))
                        )
                        .cache();

                return Flux.concat(
                        Flux.just("🚀 Starting execution...\n\n"),

                        Flux.just("STEP 1: Validation...\n"),
                        step1Validation.flatMapMany(v -> Flux.just("STEP 1: Validation SUCCESS\n\n")),

                        Flux.just("STEP 2: DML Execution...\n"),
                        dmlExecution.flatMapMany(v -> Flux.just("STEP 2: DML Execution SUCCESS\n\n")),

                        Flux.just("✅ DML completed\n\n")
                ).onErrorResume(e -> {
                    String error = extractClientFriendlyError(e);
                    return Flux.just(
                            "❌ ERROR: " + error + "\n\n",
                            "📌 STEPS TRACE:\n" + steps + "\n"
                    );
                });
            }

            // ---------------- existing DDL flow ----------------

// STEP 2
            Mono<List<String>> step2Modeling = step1Validation.flatMap(v ->
                            Mono.fromCallable(() -> {
                                steps.append("Step 2: Data Modeling -> START\n");
                                return objectCreationService.dataModeling(request);
                            }).subscribeOn(Schedulers.boundedElastic())
                    ).doOnSuccess(sql -> steps.append("Step 2: Data Modeling -> SUCCESS (")
                            .append(sql == null ? 0 : sql.size()).append(" statements)\n"))
                    .doOnError(e -> steps.append("Step 2: Data Modeling -> FAILED: ")
                            .append(extractClientFriendlyError(e)).append("\n"))
                    .cache();   // ✅ IMPORTANT

// STEP 3
            Mono<List<String>> step3DbExecution = step2Modeling.flatMap(sql ->
                    objectCreationService.dbExecution(sql)
                            .doOnSubscribe(s -> steps.append("Step 3: DB Execution -> START\n"))
                            .doOnSuccess(v -> steps.append("Step 3: DB Execution -> SUCCESS\n"))
                            .doOnError(e -> steps.append("Step 3: DB Execution -> FAILED: ")
                                    .append(extractClientFriendlyError(e)).append("\n"))
                            .thenReturn(sql)
            ).cache();   // ✅ IMPORTANT

// STEP 4
            Mono<List<String>> step4Persist = step3DbExecution.flatMap(sql ->
                    objectCreationService.scriptFileAppendOrCreation(request, sql)
                            .doOnSubscribe(s -> steps.append("Step 4: File Creation -> START\n"))
                            .doOnSuccess(v -> steps.append("Step 4: File Creation -> SUCCESS\n"))
                            .doOnError(e -> steps.append("Step 4: File Creation -> FAILED: ")
                                    .append(extractClientFriendlyError(e)).append("\n"))
                            .thenReturn(sql)
            ).cache();   // ✅ IMPORTANT

            // ---------------- FLOW ----------------
            return Flux.concat(

                    Flux.just("🚀 Starting execution...\n\n"),

                    // STEP 1
                    Flux.just("STEP 1: Validation...\n"),
                    step1Validation
                            .flatMapMany(v -> Flux.just("STEP 1: Validation SUCCESS\n\n")),

                    // STEP 2
                    Flux.just("STEP 2: Data Modeling...\n"),
                    step2Modeling
                            .flatMapMany(v -> Flux.just("STEP 2: Data Modeling SUCCESS\n\n")),

                    // STEP 3
                    Flux.just("STEP 3: DB Execution...\n"),
                    step3DbExecution
                            .flatMapMany(v -> Flux.just("STEP 3: DB Execution SUCCESS\n\n")),

                    // STEP 4
                    Flux.just("STEP 4: File Creation...\n"),
                    step4Persist
                            .flatMapMany(v -> Flux.just("STEP 4: File Creation SUCCESS (" + fileName + ")\n\n")),

                    Flux.just("✅ All steps completed\n\n")

            ).onErrorResume(e -> {
                String error = extractClientFriendlyError(e);
                return Flux.just(
                        "❌ ERROR: " + error + "\n\n",
                        "📌 STEPS TRACE:\n" + steps + "\n"
                );
            });
        });
    }

    @Override
    public Mono<String> executeFullFlow(CreateObjectRequestPayload request) {
        // Non-streaming: collect progress and return final AI summary
        return executeFullFlowProgress(request)
                .filter(line -> line.startsWith("AI_SUMMARY:"))
                .next()
                .map(line -> line.substring("AI_SUMMARY:".length()).trim())
                .switchIfEmpty(Mono.just(""));
    }

    private boolean isDownloadPrompt(String prompt) {

        if (prompt == null || prompt.isBlank()) return false;

        String p = prompt.toLowerCase();

        // --- ACTION keywords ---
        boolean actionMatch =
                p.matches(".*\\b(download|export|save|fetch|get|give|provide|share|retrieve)\\b.*");

        // --- FILE keywords ---
        boolean fileMatch =
                p.matches(".*\\b(file|sql|script|ddl|dml)\\b.*");

        // --- STRONG intent phrases ---
        boolean strongIntent =
                p.matches(".*\\b(download script|download sql|export script|save script|get sql file|give sql file|provide script file|download ddl|download dml)\\b.*");

        return (actionMatch && fileMatch) || strongIntent;
    }

    private Mono<byte[]> handleDownload(Map<String, String> meta) {
        DownloadRequestPayload request = new DownloadRequestPayload();
        request.setSchemaName(meta.get("schemaName"));
        request.setFeatureId(meta.get("featureId"));
        request.setStoryId(meta.get("storyId"));

        String scriptTypeRaw = meta.get("scriptType");
        DownloadRequestPayload.ScriptTypeEnum scriptType = null;
        if (scriptTypeRaw != null && !scriptTypeRaw.isBlank()) {
            scriptType = DownloadRequestPayload.ScriptTypeEnum.fromValue(scriptTypeRaw.trim().toUpperCase());
        }
        if (scriptType == null) {
            scriptType = DownloadRequestPayload.ScriptTypeEnum.DDL;
        }
        request.setScriptType(scriptType);

        boolean hasStoryId = meta.get("storyId") != null && !meta.get("storyId").isBlank();
        return objectCreationService.downloadScript(request);
    }

    private Mono<String> handlePreview(String prompt) {

        // Enhanced system prompt that guides AI on when to use MCP tools
        String systemPrompt = """
                You are a PostgreSQL SQL generation engine.

                Your job is to convert ANY user input into VALID PostgreSQL SQL statements.

                ==================== INPUT HANDLING ====================
                1. The user may provide:
                   - Natural language (e.g., "create employee table with id and name")
                   - Partial SQL (e.g., "create table emp(emp_id, name varchar 50)")
                   - Incorrect SQL (e.g., "varchar 2", missing commas, wrong syntax)
                   - Any SQL operation (DDL or DML)

                2. You MUST:
                   - Correct syntax errors
                   - Normalize input into valid PostgreSQL SQL
                   - Infer missing data types using best practices:
                        id → SERIAL or INT PRIMARY KEY
                        name → VARCHAR(100)
                        description → TEXT
                        date → DATE
                        timestamp → TIMESTAMP
                        amount → NUMERIC(10,2)
                        flag → BOOLEAN

                3. If input is incomplete:
                   - Auto-complete intelligently
                   - Ensure final SQL is executable

                ==================== SUPPORTED OPERATIONS ====================
                You MUST support and correctly generate:

                DDL:
                - CREATE TABLE
                - ALTER TABLE (ADD / MODIFY / DROP COLUMN)
                - CREATE INDEX
                - CREATE VIEW
                - CREATE SEQUENCE
                - DROP statements

                DML:
                - INSERT INTO
                - UPDATE
                - DELETE
                - TRUNCATE

                ==================== OUTPUT RULES ====================
                4. Output ONLY SQL. No explanation. No extra text.

                5. Formatting rules:
                   - Each statement MUST be on a single line
                   - Each statement MUST end with a semicolon (;)
                   - Use lowercase SQL keywords

                6. For CREATE TABLE:
                   - First generate CREATE TABLE
                   - Then COMMENT ON TABLE
                   - Then COMMENT ON EACH COLUMN

                7. For other operations:
                   - Output only the required SQL statements
                   - Do NOT generate comments unless it's CREATE TABLE

                ==================== EXAMPLES ====================

                Input:
                create table emp.employee(emp_id, name varchar 50)

                Output:
                create table emp.employee (emp_id serial primary key, name varchar(50));
                comment on table emp.employee is 'stores employee data';
                comment on column emp.employee.emp_id is 'unique identifier';
                comment on column emp.employee.name is 'employee name';

                Input:
                add column salary to employee

                Output:
                alter table employee add column salary numeric(10,2);

                Input:
                insert employee name and salary

                Output:
                insert into employee (name, salary) values ('sample_name', 0);

                Input:
                truncate employee table

                Output:
                truncate table employee;

                ==================== STRICT VALIDATION ====================
                8. NEVER output invalid SQL
                9. NEVER output explanation or markdown
                10. NEVER ask questions
                11. ALWAYS return executable SQL

                Generate SQL now.
                """;

        return Mono.fromCallable(() ->
                chatClient.prompt()
                        .system(systemPrompt)
                        .user(prompt)
                        .call()   // ✅ FIX: use call instead of stream
                        .content()
        );
    }

    public Mono<ChatResponse> process(ChatRequest request) {

        String prompt = request.getPrompt();
        boolean isDownload = isDownloadPrompt(prompt);

        if (isDownload) {
            return extractMetadataSmart(prompt)
                    .flatMap(meta -> handleDownload(meta)
                            .map(file -> new ChatResponse("DOWNLOAD", file)));
        }
        return handlePreview(prompt)
                .map(sql -> new ChatResponse("PREVIEW", sql));
    }

    public Mono<Map<String, String>> extractMetadataSmart(String prompt) {

        Map<String, String> regexResult = extractMetadata(prompt);

        // Do NOT call AI if regex managed to extract ANY key.
        // Only fallback when nothing meaningful was extracted at all.
        boolean hasAnyKey = regexResult.containsKey("schemaName")
                || regexResult.containsKey("featureId")
                || regexResult.containsKey("storyId")
                || regexResult.containsKey("scriptType");

        if (hasAnyKey) {
            return Mono.just(regexResult);
        }

        return extractUsingAI(prompt)
                .map(aiResult -> {
                    regexResult.putAll(aiResult);
                    return regexResult;
                });
    }


    public Mono<Map<String, String>> extractUsingAI(String prompt) {

        String systemPrompt = """
                Extract the following fields from user input:
                - schemaName
                - featureId
                - storyId
                - scriptType

                Return STRICT JSON only like:
                {
                  "schemaName": "",
                  "featureId": "",
                  "storyId": "",
                  "scriptType": ""
                }
                """;

        return chatClient.prompt()
                .system(systemPrompt)
                .user(prompt)
                .stream()
                .content()
                .collectList()
                .map(list -> String.join("", list))
                .map(raw -> {
                    try {
                        String json = extractFirstJsonObject(raw);
                        ObjectMapper mapper = new ObjectMapper();
                        return mapper.readValue(json, new TypeReference<Map<String, String>>() {
                        });
                    } catch (Exception e) {
                        LOGGER.warn("Failed to parse AI metadata JSON. Raw=" + raw + ", error=" + e.getMessage());
                        return new HashMap<String, String>();
                    }
                });
    }

    private String extractFirstJsonObject(String text) {
        if (text == null) {
            return "{}";
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return "{}";
    }

    private Map<String, String> extractMetadata(String prompt) {
        Map<String, String> result = new HashMap<>();

        if (prompt == null) return result;

        // schemaName
        Pattern schemaPattern = Pattern.compile(
                "(schema\\s*[:=]?\\s*)([a-zA-Z0-9_]+)",
                Pattern.CASE_INSENSITIVE
        );

        // featureId (id optional for flexibility)
        Pattern featurePattern = Pattern.compile(
                "(feature(?:\\s*id)?\\s*[:=]?\\s*)([a-zA-Z0-9_-]+)",
                Pattern.CASE_INSENSITIVE
        );

        // storyId (id optional)
        Pattern storyPattern = Pattern.compile(
                "(story(?:\\s*id)?\\s*[:=]?\\s*)([a-zA-Z0-9_-]+)",
                Pattern.CASE_INSENSITIVE
        );

        // scriptType (DDL / DML)
        Pattern scriptTypePattern = Pattern.compile(
                "(script\\s*type\\s*[:=]?\\s*)(DDL|DML)",
                Pattern.CASE_INSENSITIVE
        );

        // --- Match schema ---
        Matcher schemaMatcher = schemaPattern.matcher(prompt);
        if (schemaMatcher.find()) {
            result.put("schemaName", schemaMatcher.group(2));
        }

        // --- Match feature ---
        Matcher featureMatcher = featurePattern.matcher(prompt);
        if (featureMatcher.find()) {
            result.put("featureId", featureMatcher.group(2));
        }

        // --- Match story ---
        Matcher storyMatcher = storyPattern.matcher(prompt);
        if (storyMatcher.find()) {
            result.put("storyId", storyMatcher.group(2));
        }

        // --- Match scriptType ---
        Matcher scriptTypeMatcher = scriptTypePattern.matcher(prompt);
        if (scriptTypeMatcher.find()) {
            result.put("scriptType", scriptTypeMatcher.group(2).toUpperCase());
        }
        return result;
    }

    private String extractClientFriendlyError(Throwable e) {
        if (e == null) {
            return "null";
        }

        // Walk cause chain to find the first meaningful message.
        Throwable cursor = e;
        String msg = null;
        int depth = 0;
        while (cursor != null && depth++ < 10) {
            String m = cursor.getMessage();
            if (m != null && !m.isBlank() && !m.equalsIgnoreCase(cursor.getClass().getSimpleName())) {
                msg = m;
                break;
            }
            cursor = cursor.getCause();
        }

        // If still nothing, use the top-level message.
        if (msg == null || msg.isBlank()) {
            msg = e.getMessage();
        }

        // If still blank, last resort: show exception class.
        if (msg == null || msg.isBlank()) {
            return e.getClass().getSimpleName();
        }

        // 1) If it's the BaseException printable payload, extract description/error + reasonCode/source
        if (msg.contains("Errors=") && msg.contains("description='") && msg.contains("reasonCode='")) {
            String description = extractBetween(msg, "description='", "', reasonCode='");
            String reasonCode = extractBetween(msg, "reasonCode='", "'");
            String source = extractBetween(msg, "source='", "'");

            String core = description;
            if (core != null) {
                int idx = core.indexOf("ERROR:");
                if (idx >= 0) {
                    core = core.substring(idx).trim();
                }
            }

            StringBuilder out = new StringBuilder();
            if (core != null && !core.isBlank()) {
                out.append(core);
            }
            if (reasonCode != null && !reasonCode.isBlank()) {
                if (!out.isEmpty()) out.append(", ");
                out.append("reasonCode='").append(reasonCode).append("'");
            }
            if (source != null && !source.isBlank()) {
                if (!out.isEmpty()) out.append(", ");
                out.append("source='").append(source).append("'");
            }

            String finalMsg = out.toString();
            return finalMsg.isBlank() ? "null" : finalMsg;
        }

        // 2) If message contains "ERROR:", return only from ERROR: onward (useful for PSQLException text)
        int idx = msg.indexOf("ERROR:");
        if (idx >= 0) {
            return msg.substring(idx).trim();
        }

        return msg;
    }

    private String extractBetween(String text, String start, String end) {
        if (text == null) return null;
        int s = text.indexOf(start);
        if (s < 0) return null;
        s += start.length();
        int e = (end == null) ? -1 : text.indexOf(end, s);
        if (e < 0) {
            return text.substring(s).trim();
        }
        return text.substring(s, e).trim();
    }
}
