package com.mastercard.mfn.service;

import com.mastercard.mfn.configuration.exception.BadRequestException;
import com.mastercard.mfn.configuration.logging.CommonLogUtil;
import com.mastercard.mfn.configuration.logging.CommonLogger;
import com.mastercard.mfn.configuration.logging.CommonLoggerFactory;
import com.mastercard.mfn.configuration.logging.CommonLoggingConstant;
import com.mastercard.mfn.model.DataModelEntity;
import com.mastercard.mfn.model.ScriptFileCreationEntity;
import com.mastercard.mfn.repository.DataModelRepository;
import com.mastercard.mfn.repository.ObjectCreationRepository;
import com.mastercard.mfn.repository.SchemaRoleRepository;
import com.mastercard.mfn.repository.ScriptFileCreationRepository;
import com.mastercard.mfn.request.CreateObjectRequestPayload;
import com.mastercard.mfn.request.DownloadRequestPayload;
import lombok.RequiredArgsConstructor;
import net.sf.jsqlparser.JSQLParserException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.stereotype.Service;
import org.stringtemplate.v4.ST;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ObjectCreationServiceImpl implements ObjectCreationService {
    private static final CommonLogger LOGGER =
            CommonLoggerFactory.getLogger(ObjectCreationServiceImpl.class);
    @Autowired
    ScriptFileCreationRepository scriptFileCreationRepository;
    @Autowired
    DataModelRepository dataModelRepository;
    @Autowired
    SchemaRoleRepository schemaRoleRepository;
    @Autowired
    SqlModeler sqlModeler;
    @Autowired
    private ObjectCreationRepository objectCreationRepository;

    @Override
    public Mono<String> createNewObject(CreateObjectRequestPayload body) throws JSQLParserException {

        if (body == null || body.getScriptType() == null) {
            return Mono.just("SUCCESS");
        }
        if (body.getScriptType().equals(CreateObjectRequestPayload.ScriptTypeEnum.DDL)) {
            if (body.getDdlSqlScript() != null && !body.getDdlSqlScript().isEmpty()) {

                // 1) Data modeling -> 2) DB execution -> 3) Script persistence
                return Mono.fromCallable(() -> dataModeling(body))
                        .subscribeOn(Schedulers.boundedElastic())
                        .flatMap(list -> dbExecution(list).thenReturn(list))
                        .flatMap(listOfSqlStatements -> scriptFileAppendOrCreation(body, listOfSqlStatements)
                                .thenReturn(listOfSqlStatements))
                        .doOnNext(listOfSqlStatements -> LOGGER.info(
                                new CommonLogUtil.Builder()
                                        .withMessage("List of ddl sql ready for data modeling " + listOfSqlStatements)
                                        .build()
                                        .toString()))
                        .thenReturn("SUCCESS");
            }
        }
        if (body.getScriptType().equals(CreateObjectRequestPayload.ScriptTypeEnum.DML)) {
            return executeDmlFlow(body).thenReturn("SUCCESS");
        }
        return Mono.just("SUCCESS");
    }

    private Mono<Void> executeDmlFlow(CreateObjectRequestPayload body) {

        return Mono.fromCallable(() -> {
                    String schema = body.getSchemaName();
                    if (schema == null || schema.isBlank()) {
                        throw new BadRequestException(CommonLoggingConstant.CREATE_TABLE_METHOD,
                                "schemaName is required for DML execution");
                    }

                    String dml = body.getDmlSqlScript();
                    if (dml == null || dml.isBlank()) {
                        throw new BadRequestException(CommonLoggingConstant.CREATE_TABLE_METHOD,
                                "dmlSqlScript is required for DML execution");
                    }

                    String normalized = dml.trim();

                    // Reject DDL keywords inside DML script
                    if (containsDdlStatements(normalized)) {
                        throw new BadRequestException(CommonLoggingConstant.CREATE_TABLE_METHOD,
                                "DDL statements are not allowed when scriptType is DML. Please send only DML (INSERT/UPDATE/DELETE/MERGE)."
                        );
                    }

                    // 1) Attach schema if missing in DML script
                    String dmlWithSchema = attachSchemaToDml(schema, normalized);

                    // 2) Extract target table and validate it exists
                    String tableName = extractDmlTargetTable(dmlWithSchema);
                    if (tableName == null || tableName.isBlank()) {
                        throw new BadRequestException(CommonLoggingConstant.CREATE_TABLE_METHOD,
                                "Unable to detect target table from DML. Supported: INSERT/UPDATE/DELETE/MERGE/TRUNCATE");
                    }

                    Boolean exists = objectCreationRepository.isExistingTable(schema, tableName);
                    if (!Boolean.TRUE.equals(exists)) {
                        throw new BadRequestException(CommonLoggingConstant.CREATE_TABLE_METHOD,
                                "Table does not exist: " + schema + "." + tableName);
                    }
                    return dmlWithSchema;
                })
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(dmlWithSchema ->
                        // 3) Execute DML (blocking) on boundedElastic
                        Mono.fromRunnable(() -> {
                                    try {
                                        objectCreationRepository.createDBObject(dmlWithSchema);
                                    } catch (BadSqlGrammarException ex) {
                                        throw new BadRequestException(CommonLoggingConstant.CREATE_TABLE_METHOD,
                                                extractPostgreSqlError("SQL error: " + ex.getMessage()));
                                    } catch (Exception ex) {
                                        throw new BadRequestException(CommonLoggingConstant.CREATE_TABLE_METHOD,
                                                extractPostgreSqlError("Unexpected error while executing DML: " + ex.getMessage()));
                                    }
                                })
                                .subscribeOn(Schedulers.boundedElastic())
                                // 4) Persist DML script to DB AFTER successful execution
                                .then(Mono.defer(() -> {
                                    CreateObjectRequestPayload.ScriptTypeEnum originalType = body.getScriptType();
                                    body.setScriptType(CreateObjectRequestPayload.ScriptTypeEnum.DML);
                                    return saveScriptToDatabase(body, dmlWithSchema)
                                            .doFinally(sig -> body.setScriptType(originalType));
                                }))
                );
    }

    private boolean containsDdlStatements(String sql) {
        if (sql == null) return false;

        // remove quoted strings to avoid false positives: "create" inside a value
        String withoutStrings = sql.replaceAll("'([^']|'')*'", "''");
        String s = withoutStrings.toLowerCase();

        // Quick blocklist for DDL keywords
        return s.matches("(?s).*\\b(create|alter|drop|truncate|comment|grant|revoke|rename)\\b.*");
    }

    /**
     * Attaches schemaName to common DML statements when the table name is not schema-qualified.
     * Covers INSERT, UPDATE, DELETE, MERGE, TRUNCATE.
     */
    private String attachSchemaToDml(String schemaName, String dml) {

        String s = dml;

        // INSERT INTO table ...  -> INSERT INTO schema.table ...
        s = s.replaceAll("(?i)\\binsert\\s+into\\s+(?!" + Pattern.quote(schemaName) + "\\.)((?:\\\"[^\\\"]+\\\"|[A-Za-z_][A-ZaZ0-9_]*))\\b",
                "INSERT INTO " + schemaName + ".$1");

        // UPDATE table SET ... -> UPDATE schema.table SET ...
        s = s.replaceAll("(?i)\\bupdate\\s+(?!" + Pattern.quote(schemaName) + "\\.)((?:\\\"[^\\\"]+\\\"|[A-Za-z_][A-ZaZ0-9_]*))\\b",
                "UPDATE " + schemaName + ".$1");

        // DELETE FROM table ... -> DELETE FROM schema.table ...
        s = s.replaceAll("(?i)\\bdelete\\s+from\\s+(?!" + Pattern.quote(schemaName) + "\\.)((?:\\\"[^\\\"]+\\\"|[A-Za-z_][A-ZaZ0-9_]*))\\b",
                "DELETE FROM " + schemaName + ".$1");

        // MERGE INTO table ... -> MERGE INTO schema.table ...
        s = s.replaceAll("(?i)\\bmerge\\s+into\\s+(?!" + Pattern.quote(schemaName) + "\\.)((?:\\\"[^\\\"]+\\\"|[A-Za-z_][A-ZaZ0-9_]*))\\b",
                "MERGE INTO " + schemaName + ".$1");

        // TRUNCATE table ... OR TRUNCATE TABLE table ... -> TRUNCATE TABLE schema.table ...
        s = s.replaceAll("(?i)\\btruncate\\s+(table\\s+)?(?!" + Pattern.quote(schemaName) + "\\.)((?:\\\"[^\\\"]+\\\"|[A-Za-z_][A-ZaZ0-9_]*))\\b",
                "TRUNCATE TABLE " + schemaName + ".$2");

        return s;
    }

    /**
     * Extracts the target table name from schema-qualified DML.
     * Returns only the table name (without schema).
     */
    private String extractDmlTargetTable(String dmlWithSchema) {

        String s = dmlWithSchema.trim();

        // INSERT INTO schema.table
        Matcher m = Pattern.compile("(?i)\\binsert\\s+into\\s+([A-Za-z_][A-Za-z0-9_]*)\\.([A-Za-z_][A-ZaZ0-9_\\\"]*)").matcher(s);
        if (m.find()) return stripQuotes(m.group(2));

        // UPDATE schema.table
        m = Pattern.compile("(?i)\\bupdate\\s+([A-Za-z_][A-ZaZ0-9_]*)\\.([A-Za-z_][A-ZaZ0-9_\\\"]*)").matcher(s);
        if (m.find()) return stripQuotes(m.group(2));

        // DELETE FROM schema.table
        m = Pattern.compile("(?i)\\bdelete\\s+from\\s+([A-ZaZ_][A-ZaZ0-9_]*)\\.([A-Za-z_][A-ZaZ0-9_\\\"]*)").matcher(s);
        if (m.find()) return stripQuotes(m.group(2));

        // MERGE INTO schema.table
        m = Pattern.compile("(?i)\\bmerge\\s+into\\s+([A-Za-z_][A-ZaZ0-9_]*)\\.([A-Za-z_][A-ZaZ0-9_\\\"]*)").matcher(s);
        if (m.find()) return stripQuotes(m.group(2));

        // TRUNCATE TABLE schema.table
        m = Pattern.compile("(?i)\\btruncate\\s+table\\s+([A-Za-z_][A-ZaZ0-9_]*)\\.([A-Za-z_][A-ZaZ0-9_\\\"]*)").matcher(s);
        if (m.find()) return stripQuotes(m.group(2));

        return null;
    }

    private String stripQuotes(String identifier) {
        if (identifier == null) return null;
        return identifier.replace("\"", "").trim();
    }

    /**
     * Method 1: Data modeling.
     * Converts the incoming request into a list of modeled SQL statements.
     */
    @Override
    public List<String> dataModeling(CreateObjectRequestPayload body) throws JSQLParserException {
        Map<String, String> actlToShortNameMap = dataModelRepository.findAll().stream()
                .collect(Collectors.toMap(
                        e -> e.getActlName().toUpperCase(),
                        DataModelEntity::getShrtName
                ));

        return sqlModeler.modelSqlStatements(body, actlToShortNameMap);
    }

    /**
     * Method 2: DB execution.
     * Joins modeled SQL statements and executes them against the database.
     */
    public Mono<Void> dbExecution(List<String> listOfSqlStatements) {
        return executeDdl(joinSqlStatements(listOfSqlStatements));
    }

    /**
     * Method 3: Script file append or creation.
     * Formats the modeled statements (adds comments/grants) and saves into DB.
     */
    @Override
    public Mono<Void> scriptFileAppendOrCreation(CreateObjectRequestPayload requestPayload, List<String> listOfSqlStatements) {

        return Mono.fromCallable(() -> addTableCommentsToCreateStatements(requestPayload.getSchemaName(), listOfSqlStatements))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(finalScript -> saveScriptToDatabase(requestPayload, finalScript))
                .doOnSubscribe(s -> LOGGER.info("Step 4: Persist script START (featureId=" + requestPayload.getFeatureId()
                        + ", storyId=" + requestPayload.getStoryId() + ", schema=" + requestPayload.getSchemaName() + ")"))
                .doOnSuccess(v -> LOGGER.info("Step 4: Persist script SUCCESS"))
                .doOnError(ex -> LOGGER.error("Step 4: Persist script FAILED: " + ex.getMessage()));
    }

    public String addTableCommentsToCreateStatements(String schemaName, List<String> sqlStatements) {
        Map<String, String> tableComments = collectTableComments(sqlStatements);
        List<String> formattedStatements = new ArrayList<>();
        AtomicInteger scriptCounter = new AtomicInteger(1);

        for (String stmt : sqlStatements) {
            String trimmedStmt = stmt == null ? "" : stmt.trim();
            if (trimmedStmt.isEmpty()) {
                continue;
            }

            StatementKind kind = detectStatementKind(trimmedStmt);

            // 1) View handling (special because we need to extract view name using "... view <name> as")
            if (kind == StatementKind.VIEW) {
                formattedStatements.add(handleViewStatement(schemaName, trimmedStmt));
                continue;
            }

            // 2) Table/Sequence/MV/Function/Procedure handling
            if (kind != StatementKind.OTHER) {
                String objectName = extractObjectNameForKind(kind, trimmedStmt);
                if (objectName != null && !objectName.isBlank()) {
                    formattedStatements.add(handleDbObjectStatement(schemaName, tableComments, scriptCounter, kind, trimmedStmt, objectName));
                    continue;
                }
            }

            // 3) Other statements (e.g. ALTER TABLE) -> keep original SQL
            formattedStatements.add("\n" + ensureEndsWithSemicolon(trimmedStmt));
        }

        return String.join("\n", formattedStatements);
    }

    private Map<String, String> collectTableComments(List<String> sqlStatements) {

        Map<String, String> tableComments = new HashMap<>();
        if (sqlStatements == null || sqlStatements.isEmpty()) {
            return tableComments;
        }

        Pattern commentTablePattern = Pattern.compile(
                "(?i)^comment\\s+on\\s+table\\s+([\\w\\.\\\"]+)\\s+is\\s+'(.*)'\\s*;?"
        );

        for (String stmt : sqlStatements) {
            if (stmt == null) continue;
            Matcher matcher = commentTablePattern.matcher(stmt.trim());
            if (matcher.find()) {
                String fullTableName = matcher.group(1).replace("\"", "");
                String comment = matcher.group(2).trim();
                tableComments.put(fullTableName.toLowerCase(), comment);
            }
        }
        return tableComments;
    }

    private enum StatementKind {
        TABLE, SEQUENCE, MATERIALIZED_VIEW, FUNCTION_OR_PROCEDURE, VIEW, OTHER
    }

    private StatementKind detectStatementKind(String trimmedStmt) {
        String lower = trimmedStmt.toLowerCase();

        if (lower.startsWith("create or replace view ") || lower.startsWith("create view")) {
            return StatementKind.VIEW;
        }
        if (lower.startsWith("create table")) {
            return StatementKind.TABLE;
        }
        if (lower.startsWith("create sequence")) {
            return StatementKind.SEQUENCE;
        }
        if (lower.startsWith("create materialized view") || lower.startsWith("create or replace materialized view ")) {
            return StatementKind.MATERIALIZED_VIEW;
        }
        if (lower.startsWith("create function") || lower.startsWith("create procedure")
                || lower.startsWith("create or replace function") || lower.startsWith("create or replace procedure")) {
            return StatementKind.FUNCTION_OR_PROCEDURE;
        }
        return StatementKind.OTHER;
    }

    private String handleViewStatement(String schemaName, String trimmedStmt) {
        // Regex: create (or replace)? view <name> as
        Pattern pattern = Pattern.compile("(?i)create\\s+(or\\s+replace\\s+)?view\\s+([\\w\\.\\\"]+)\\s+as");
        Matcher matcher = pattern.matcher(trimmedStmt);

        if (!matcher.find()) {
            return "\n" + ensureEndsWithSemicolon(trimmedStmt);
        }

        String fullViewName = matcher.group(2).replace("\"", "").trim();
        String objectName = fullViewName.contains(".") ? fullViewName.split("\\.")[1] : fullViewName;

        String stmtWithSemicolon = ensureEndsWithSemicolon(trimmedStmt);
        String blockWithGrant = grantOnTable(formatViewAndMVSql(stmtWithSemicolon), schemaName, objectName);
        return String.join("\n", blockWithGrant);
    }

    private String handleDbObjectStatement(String schemaName,
                                          Map<String, String> tableComments,
                                          AtomicInteger scriptCounter,
                                          StatementKind kind,
                                          String trimmedStmt,
                                          String objectName) {

        String stmtWithSemicolon = ensureEndsWithSemicolon(trimmedStmt);

        if (kind == StatementKind.TABLE) {
            String comment = tableComments.get((schemaName + "." + objectName).toLowerCase());
            String commentBlock = getScriptCommentForTableCreation(objectName.toUpperCase(), comment, scriptCounter);
            return grantOnTable(commentBlock + formatCreateTableSql(stmtWithSemicolon), schemaName, objectName);
        }

        if (kind == StatementKind.SEQUENCE) {
            return grantOnSequence("\n" + stmtWithSemicolon, schemaName, objectName);
        }

        if (kind == StatementKind.MATERIALIZED_VIEW) {
            return grantOrMV("\n" + formatViewAndMVSql(stmtWithSemicolon), schemaName, objectName);
        }

        if (kind == StatementKind.FUNCTION_OR_PROCEDURE) {
            return grantOnRoutine("\n" + stmtWithSemicolon, schemaName, objectName);
        }

        return "\n" + stmtWithSemicolon;
    }

    private String ensureEndsWithSemicolon(String sql) {
        String t = sql == null ? "" : sql.trim();
        if (t.isEmpty()) return t;
        return t.endsWith(";") ? t : t + ";";
    }

    private String extractObjectNameForKind(StatementKind kind, String trimmedStmt) {
        String lower = trimmedStmt.toLowerCase();
        String normalized = lower.replaceAll("\\s+", " ").trim();
        String[] parts = normalized.split(" ");

        int idx = objectNameIndex(kind, parts);
        if (idx < 0 || parts.length <= idx) {
            return null;
        }

        String objectToken = parts[idx];
        // functions/procedures may come like: my_func(args...
        if (kind == StatementKind.FUNCTION_OR_PROCEDURE && objectToken.contains("(")) {
            objectToken = objectToken.substring(0, objectToken.indexOf('('));
        }

        String fullObjectName = objectToken.replace("\"", "").trim();
        String[] nameParts = fullObjectName.split("\\.");
        return nameParts.length == 2 ? nameParts[1] : nameParts[0];
    }

    private int objectNameIndex(StatementKind kind, String[] parts) {
        // Base patterns:
        // create table <name>
        // create sequence <name>
        // create materialized view <name>
        // create or replace materialized view <name>
        // create function <name>(...)
        // create or replace function <name>(...)

        int idx = 2;

        // OR REPLACE shifts name position for MV and function/procedure
        boolean hasOrReplace = parts.length > 3 && "or".equalsIgnoreCase(parts[2]) && "replace".equalsIgnoreCase(parts[3]);
        if (hasOrReplace) {
            idx = 4;
        }

        if (kind == StatementKind.MATERIALIZED_VIEW) {
            // create materialized view <name>
            if (!hasOrReplace && parts.length > 3 && "materialized".equalsIgnoreCase(parts[2]) && "view".equalsIgnoreCase(parts[3])) {
                idx = 4;
            }
            // create or replace materialized view <name>
            if (hasOrReplace && parts.length > 5 && "materialized".equalsIgnoreCase(parts[4]) && "view".equalsIgnoreCase(parts[5])) {
                idx = 6;
            }
        }

        // IF NOT EXISTS can exist on table/sequence/materialized view
        boolean supportsIfNotExists = (kind == StatementKind.TABLE || kind == StatementKind.SEQUENCE || kind == StatementKind.MATERIALIZED_VIEW);
        if (supportsIfNotExists && parts.length > idx + 2
                && "if".equalsIgnoreCase(parts[idx])
                && "not".equalsIgnoreCase(parts[idx + 1])
                && "exists".equalsIgnoreCase(parts[idx + 2])) {
            idx = idx + 3;
        }

        return idx;
    }
    public String formatCreateTableSql(String sql) {
        if (sql == null || sql.trim().isEmpty()) return sql;

        String trimmed = sql.trim();
        String lower = trimmed.toLowerCase();

        if (!lower.startsWith("create table")) {
            return sql;
        }
        StringBuilder result = new StringBuilder();
        int bracketLevel = 0;
        boolean newLineStarted = false;

        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);

            if (ch == '(') {
                bracketLevel++;

                if (bracketLevel == 1) {
                    // Only for table columns block
                    result.append(" (\n");
                    newLineStarted = true;
                } else {
                    // Keep as-is for varchar(100), numeric(10,2)
                    result.append(ch);
                }
            }
            else if (ch == ')') {
                if (bracketLevel == 1) {
                    result.append("\n)");
                } else {
                    result.append(ch);
                }
                bracketLevel--;
            }
            else if (ch == ',' && bracketLevel == 1) {
                result.append(",\n");
                newLineStarted = true;
            }
            else {
                if (newLineStarted && bracketLevel == 1) {
                    result.append("    "); // indent
                    newLineStarted = false;
                }
                result.append(ch);
            }
        }
        return result.toString();
    }

    public String formatViewAndMVSql(String sql) {
        if (sql == null || sql.trim().isEmpty()) return sql;

        String formatted = sql.trim();

        // Normalize spaces
        formatted = formatted.replaceAll("\\s+", " ");

        // Break major clauses
        formatted = formatted
                .replaceAll("(?i)\\bcreate materialized view\\b", "create materialized view")
                .replaceAll("(?i)\\bcreate view\\b", "create view")
                .replaceAll("(?i)\\bas select\\b", "as\nselect")
                .replaceAll("(?i)\\bselect\\b", "select\n    ")
                .replaceAll("(?i)\\bfrom\\b", "\nfrom\n    ")
                .replaceAll("(?i)\\bwhere\\b", "\nwhere\n    ")
                .replaceAll("(?i)\\bgroup by\\b", "\ngroup by\n    ")
                .replaceAll("(?i)\\border by\\b", "\norder by\n    ");

        // Handle joins
        formatted = formatted
                .replaceAll("(?i)\\binner join\\b", "\ninner join")
                .replaceAll("(?i)\\bleft join\\b", "\nleft join")
                .replaceAll("(?i)\\bright join\\b", "\nright join")
                .replaceAll("(?i)\\bjoin\\b", "\njoin");

        // Split SELECT columns safely (ignore commas inside parentheses)
        StringBuilder result = new StringBuilder();
        int bracketLevel = 0;

        for (int i = 0; i < formatted.length(); i++) {
            char ch = formatted.charAt(i);

            if (ch == '(') {
                bracketLevel++;
                result.append(ch);
            } else if (ch == ')') {
                bracketLevel--;
                result.append(ch);
            } else if (ch == ',' && bracketLevel == 0) {
                result.append(",\n    ");
            } else {
                result.append(ch);
            }
        }
        // Cleanup extra spaces before new lines
        return result.toString()
                .replaceAll(" +\n", "\n")
                .trim();
    }

    public String joinSqlStatements(List<String> sqlStatements) {
        return sqlStatements.stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.endsWith(";") ? s : s + ";")
                .collect(Collectors.joining("\n"));
    }

    private String getScriptCommentForTableCreation(String tableName, String comments, AtomicInteger scriptCounter) {
        int scriptNum = scriptCounter.getAndIncrement();

        String addedComments = comments == null ? " Table created to store the data " : comments;

        return "-- ====================================================================================\n" +
                "--  Script " + scriptNum + ": Create table " + tableName + "\n" +
                "--  Description: " + addedComments + ".\n" +
                "-- ====================================================================================\n";
    }


    @Override
    public Mono<byte[]> downloadScript(DownloadRequestPayload body) {
        LOGGER.info(
                new CommonLogUtil.Builder()
                        .withMessage("Download scripts of: " + body.getSchemaName())
                        .build()
                        .toString()
        );

        return Mono.fromSupplier(() -> {
            if (body == null || body.getScriptType() == null) {
                throw new BadRequestException(
                        CommonLoggingConstant.CREATE_TABLE_METHOD,
                        extractPostgreSqlError("scriptType is mandatory for download")
                );
            }

            String scriptType = body.getScriptType().name();

            String featureId = body.getFeatureId();
            String storyId = body.getStoryId();
            String schema = body.getSchemaName();

            boolean hasFeature = featureId != null && !featureId.isBlank();
            boolean hasStory = storyId != null && !storyId.isBlank();
            boolean hasSchema = schema != null && !schema.isBlank();

            List<ScriptFileCreationEntity> scripts;

            // 4) featureId + storyId + schema
            if (hasFeature && hasStory && hasSchema) {
                scripts = scriptFileCreationRepository
                        .findByFeatureIdAndStoryIdAndSchmAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
                                featureId, storyId, schema, scriptType);
            }
            // 3) featureId + schema
            else if (hasFeature && hasSchema) {
                scripts = scriptFileCreationRepository
                        .findByFeatureIdAndSchmAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
                                featureId, schema, scriptType);
            }
            // 6) storyId + schema
            else if (hasStory && hasSchema) {
                scripts = scriptFileCreationRepository
                        .findByStoryIdAndSchmAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
                                storyId, schema, scriptType);
            }
            // 1) featureId only
            else if (hasFeature) {
                scripts = scriptFileCreationRepository
                        .findByFeatureIdAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
                                featureId, scriptType);
            }
            // 5) storyId only
            else if (hasStory) {
                scripts = scriptFileCreationRepository
                        .findByStoryIdAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
                                storyId, scriptType);
            }
            // 2) schema only
            else if (hasSchema) {
                scripts = scriptFileCreationRepository
                        .findBySchmAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
                                schema, scriptType);
            } else {
                throw new BadRequestException(
                        CommonLoggingConstant.CREATE_TABLE_METHOD,
                        extractPostgreSqlError("At least one of featureId, storyId, or schemaName must be provided")
                );
            }

            if (scripts == null || scripts.isEmpty()) {
                throw new BadRequestException(
                        CommonLoggingConstant.CREATE_TABLE_METHOD,
                        extractPostgreSqlError("No scripts found for the given criteria")
                );
            }

            var combinedScript = new StringBuilder();
            int count = 1;

            for (var script : scripts) {
                var scriptText = new String(script.getFileContent(), StandardCharsets.UTF_8);
                combinedScript
                        .append("-- =============================================================\n")
                        .append(String.format("-- File Number #%d%n", count++))
                        .append(String.format("-- File Name: %s%n", script.getFileName()))
                        .append("-- =============================================================\n")
                        .append(scriptText.strip())
                        .append("\n\n");
            }
            return combinedScript.toString().getBytes(StandardCharsets.UTF_8);
        });
    }
    public Mono<Void> executeDdl1(String ddlString) {

        try {
            LOGGER.info("Generated DDL SQL: {}" + ddlString);
            objectCreationRepository.createDBObject(ddlString);
        } catch (BadSqlGrammarException ex) {
            String errorMessage = "SQL error: " + ex.getMessage();
            throw new BadRequestException(
                    CommonLoggingConstant.CREATE_TABLE_METHOD, extractPostgreSqlError(errorMessage));
        } catch (Exception ex) {
            String errorMessage = "Unexpected error while executing ddl scripts: " + ex.getMessage();
            throw new BadRequestException(
                    CommonLoggingConstant.CREATE_TABLE_METHOD, extractPostgreSqlError(errorMessage));
        }
        return Mono.empty();
    }

    public  Mono<Void> executeDdl(String ddlString) {

        return Mono.fromRunnable(() -> {
            try {
                LOGGER.info("Generated DDL SQL: "+ ddlString);
                objectCreationRepository.createDBObject(ddlString);

            } catch (BadSqlGrammarException ex) {
                String errorMessage = extractPostgreSqlError(ex.getMessage());
                LOGGER.error("DB ERROR: "+ errorMessage);

                throw new BadRequestException(
                        CommonLoggingConstant.CREATE_TABLE_METHOD,
                        errorMessage
                );

            } catch (Exception ex) {
                String errorMessage = extractPostgreSqlError(ex.getMessage());
                LOGGER.error("Unexpected DB ERROR: "+ errorMessage);

                throw new BadRequestException(
                        CommonLoggingConstant.CREATE_TABLE_METHOD,
                        errorMessage
                );
            }
        });
    }

    private String grantOnTable(String finalString, String schema, String tableName) {
        return schemaRoleRepository.findBySchemaNameIgnoreCase(schema)
                .map(roleEntity -> finalString + "\n" + "\n"
                        + "GRANT SELECT ON TABLE " + schema + "." + tableName + " TO " + roleEntity.getReadRole() + ";\n"
                        + "GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE " + schema + "." + tableName + " TO " + roleEntity.getWriteRole() + ";")
                .orElse(finalString);
    }

    private String grantOnSequence(String finalString, String schema, String tableName) {
        return schemaRoleRepository.findBySchemaNameIgnoreCase(schema)
                .map(roleEntity -> finalString + "\n" + "\n"
                        + "GRANT SELECT ON SEQUENCE " + schema + "." + tableName + " TO " + roleEntity.getReadRole() + ";\n"
                        + "GRANT SELECT, USAGE ON SEQUENCE " + schema + "." + tableName + " TO " + roleEntity.getWriteRole() + ";")
                .orElse(finalString);
    }

    private String grantOrMV(String finalString, String schema, String tableName) {
        return schemaRoleRepository.findBySchemaNameIgnoreCase(schema)
                .map(roleEntity -> finalString + "\n\n"
                        + "GRANT ALL ON TABLE " + schema + "." + tableName + " TO mfn_app WITH GRANT OPTION;\n"
                        + "GRANT SELECT ON TABLE " + schema + "." + tableName + " TO " + roleEntity.getReadRole() + ";\n"
                        + "GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE " + schema + "." + tableName + " TO " + roleEntity.getWriteRole() + ";")
                .orElse(finalString);
    }

    private String grantOnRoutine(String finalString, String schema, String routineName) {
        return schemaRoleRepository.findBySchemaNameIgnoreCase(schema)
                .map(roleEntity -> finalString + "\n\n"
                        + "GRANT EXECUTE ON FUNCTION " + schema + "." + routineName + " TO " + roleEntity.getReadRole() + ";\n"
                        + "GRANT EXECUTE ON FUNCTION " + schema + "." + routineName + " TO " + roleEntity.getWriteRole() + ";")
                .orElse(finalString);
    }

    /**
     * Extracts the exact PostgreSQL error message after "PSQLException: ERROR:"
     */
    private String extractPostgreSqlError(String message) {
        if (message == null) return "Unknown SQL error occurred";

        String errorKeyword = "PSQLException: ERROR:";
        int index = message.indexOf(errorKeyword);

        if (index != -1) {
            return message.substring(index + errorKeyword.length()).trim();
        }
        return message;
    }

    public Mono<Void> saveScriptToDatabase(CreateObjectRequestPayload request, String finalScript) {

        return Mono.fromCallable(() -> {
                    String featureId = request.getFeatureId();
                    String schema = request.getSchemaName();
                    String storyId = request.getStoryId();
                    String scriptType = request.getScriptType().name();

                    String timeStamp = java.time.OffsetDateTime.now()
                            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));

                    String fileName = featureId + "_" + storyId + "_" + schema + "_" + scriptType + "_" + timeStamp + ".sql";

                    String header = "-- ====================================================================================\n"
                            + "-- FeatureId : " + featureId + "\n"
                            + "-- StoryId   : " + storyId + "\n"
                            + "-- Schema    : " + schema + "\n"
                            + "-- ScriptType: " + scriptType + "\n"
                            + "-- CreatedAt : " + timeStamp + "\n"
                            + "-- ====================================================================================\n\n";

                    ScriptFileCreationEntity newEntity = new ScriptFileCreationEntity();
                    newEntity.setFeatureId(featureId);
                    newEntity.setStoryId(storyId);
                    newEntity.setSchm(schema);
                    newEntity.setScriptType(scriptType);
                    newEntity.setFileName(fileName);
                    newEntity.setFileContent((header + finalScript).getBytes(StandardCharsets.UTF_8));

                    OffsetDateTime now = OffsetDateTime.now();
                    newEntity.setCreatedDate(now);
                    newEntity.setUpdatedDate(now);
                    newEntity.setNumberOfAppend(0);
                    newEntity.setCreatedUser(request.getUserId());
                    newEntity.setLastUpdatedUser(request.getUserId());
                    newEntity.setIsReleased(false);

                    // These columns are NOT NULL in SCRPT_DTL. Default them to 0.
                    newEntity.setNumberOfNewTable(0);
                    newEntity.setNumberOfNewIndex(0);
                    newEntity.setNumberOfNewView(0);
                    newEntity.setNumberOfNewMv(0);
                    newEntity.setNumberOfNewFunction(0);
                    newEntity.setNumberOfNewSequence(0);
                    newEntity.setNumberOfAltrTable(0);
                    newEntity.setNumberOfModifyMV(0);
                    newEntity.setNumberOfModifyView(0);
                    newEntity.setNumberOfModifySequence(0);
                    newEntity.setNumberOfModifyFunction(0);
                    newEntity.setNumberOfModifyIndex(0);
                    newEntity.setViewOrProcedureBackup(request.getViewOrProcedureBackup());

                    return scriptFileCreationRepository.save(newEntity);
                })
                .subscribeOn(Schedulers.boundedElastic())
                .doOnNext(saved -> LOGGER.info("Saved script entity in DB (fileName=" + saved.getFileName() + ")"))
                .then();
    }

}
