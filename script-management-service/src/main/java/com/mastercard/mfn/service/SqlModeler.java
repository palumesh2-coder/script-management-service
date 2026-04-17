package com.mastercard.mfn.service;

import com.mastercard.mfn.configuration.exception.BadRequestException;
import com.mastercard.mfn.configuration.logging.CommonLoggingConstant;
import com.mastercard.mfn.model.ViewDetails;
import com.mastercard.mfn.repository.ObjectCreationRepository;
import com.mastercard.mfn.request.CreateObjectRequestPayload;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.create.table.ColumnDefinition;
import net.sf.jsqlparser.statement.create.table.CreateTable;
import net.sf.jsqlparser.statement.create.table.ForeignKeyIndex;
import net.sf.jsqlparser.statement.create.table.Index;
import net.sf.jsqlparser.statement.delete.Delete;
import net.sf.jsqlparser.statement.insert.Insert;
import net.sf.jsqlparser.statement.merge.Merge;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.truncate.Truncate;
import net.sf.jsqlparser.statement.update.Update;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Component
public class SqlModeler {
    private final Pattern dmlPattern =
            Pattern.compile("(?i)^\\s*(INSERT|UPDATE|DELETE|MERGE|TRUNCATE)\\b");
    private final Pattern commentPattern =
            Pattern.compile("(?s)/\\*.*?\\*/|--.*?$", Pattern.MULTILINE);
    @Autowired
    private ObjectCreationRepository objectCreationRepository;

    public List<String> ddlSqlParser(String input) {
        List<String> sqlStatements = new ArrayList<>();
        String[] rawStatements = input.split("(?<=;)");

        for (String rawStatement : rawStatements) {
            String original = rawStatement.trim().toLowerCase();
            String partitionClause = null;
            String modifiedStmt = original;

            if (original.isEmpty()) continue;

            // Skip GRANT statements
            if (original.toUpperCase().startsWith("GRANT")) {
                continue;
            }
            // Check for comments
            Matcher commentMatcher = commentPattern.matcher(original);
            if (commentMatcher.find()) {
                throw new BadRequestException(
                        CommonLoggingConstant.DDL_SQL_PARSER,
                        "Comments not allowed. Please remove commented lines and try again.");
            }
            Pattern partitionPattern = Pattern.compile("PARTITION BY .*", Pattern.CASE_INSENSITIVE);
            Matcher matcher = partitionPattern.matcher(original);
            if (matcher.find()) {
                partitionClause = matcher.group();
                modifiedStmt = original.substring(0, matcher.start()).trim();
            }
            if (original.startsWith("create sequence") || original.startsWith("create sequence if not exists")) {
                modifiedStmt = original;
            } else {
                try {
                    Statement statement = CCJSqlParserUtil.parse(modifiedStmt);

                    // Detect and block DML
                    if (statement instanceof Insert
                            || statement instanceof Update
                            || statement instanceof Delete
                            || statement instanceof Merge
                            || statement instanceof Truncate) {
                        throw new BadRequestException(
                                CommonLoggingConstant.DDL_SQL_PARSER,
                                "DML not allowed with DDL. Please separate them. " + statement);
                    }

                } catch (JSQLParserException e) {
                    throw new BadRequestException(
                            CommonLoggingConstant.DDL_SQL_PARSER + ": " + "Invalid SQL: " + original,
                            e.getMessage());
                }
            }
            if (partitionClause != null) {
                modifiedStmt += " " + partitionClause;
            }
            sqlStatements.add(modifiedStmt);
        }
        return sqlStatements;
    }

    public List<String> modelSqlStatements(
            CreateObjectRequestPayload body, Map<String, String> actlToShortNameMap)
            throws JSQLParserException {
        List<String> result = new ArrayList<>();
        String schemaName = body.getSchemaName();
        List<String> statements = ddlSqlParser(body.getDdlSqlScript());

        for (String stmt : statements) {
            String lowerStmt = stmt.toLowerCase();

            if (lowerStmt.startsWith("--") || lowerStmt.startsWith("/*")) continue;

            if (matchesDml(stmt)) {
                throw new BadRequestException("DML not allowed with DDL");
            }
            if (lowerStmt.startsWith("create table")) {
                result.add(modelCreateTable(schemaName, stmt, actlToShortNameMap));
            } else if (lowerStmt.startsWith("comment on column") || lowerStmt.startsWith("comment on table")) {
                result.add(modelCommentStatement(schemaName, stmt, actlToShortNameMap));
            } else if (lowerStmt.startsWith("alter table")) {
                result.add(modelAlterTableStatement(schemaName, stmt, actlToShortNameMap));
            } else if (lowerStmt.startsWith("create index") || lowerStmt.startsWith("create unique index") || lowerStmt.startsWith("alter index")) {
                result.add(modelIndexStatement(schemaName, stmt, actlToShortNameMap));
            } else if (lowerStmt.startsWith("create view") || lowerStmt.startsWith("create or replace view")
                    || lowerStmt.startsWith("create materialized view") || lowerStmt.startsWith("create or replace materialized view")) {
                String modelString = modelViewStatement(schemaName, stmt, actlToShortNameMap, null);
                String trimmedStmt = stmt.trim();
                String[] strSplit = modelString.split(",", 3);
                String originalViewName = strSplit[1];
                String modelViewName = strSplit[0];

                // setting backup for existing view (view definition)
                String bkupForExistingView = (strSplit.length == 3 && !strSplit[2].isBlank()) ? strSplit[2] : null;
                body.setViewOrProcedureBackup(bkupForExistingView);
                String dropStmt = addDropViewStmnt(modelViewName, lowerStmt.startsWith("create materialized view"));
                result.add(dropStmt);
                // Replace old full name with modeled full name
                trimmedStmt = trimmedStmt.replaceFirst(
                        Pattern.quote(originalViewName),
                        Matcher.quoteReplacement(modelViewName)
                );
                result.add(trimmedStmt);
            } else if (lowerStmt.startsWith("create sequence") || lowerStmt.startsWith("create sequence if not exists")) {
                result.add(modelCreateSequence(schemaName, stmt, actlToShortNameMap));
            } else {
                // Check extra validation for missing schema name in it and add schema name if needed
                result.add(stmt);
            }
        }

        // Post-pass validation: ensure schema is attached wherever missing
        // (prevents DB execution failures like: ERROR: schema "X" does not exist / relation does not exist)
        if (schemaName != null && !schemaName.isBlank()) {
            List<String> validated = new ArrayList<>(result.size());
            for (String s : result) {
                validated.add(ensureSchemaOnStatement(schemaName, s));
            }
            result = validated;
        }

        return result;
    }

    private String addDropViewStmnt(String viewName, boolean isMv) {

        if (isMv) {
            return "DROP MATERIALIZED VIEW IF EXISTS" + " " + viewName;
        }
        return "DROP VIEW IF EXISTS" + " " + viewName;
    }

    /**
     * Ensure statements don't fail due to missing schema qualification.
     * If the statement already contains a schema-qualified object (schema.table), it is returned as-is.
     * Otherwise, we prefix the first object reference with "schemaName." for common DDL patterns.
     */
    private String ensureSchemaOnStatement(String schemaName, String stmt) {
        if (schemaName == null || schemaName.isBlank() || stmt == null) {
            return stmt;
        }

        String s = stmt.trim();

        // ALTER TABLE table ...
        s = s.replaceAll("(?i)^\\s*alter\\s+table\\s+(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?",
                "ALTER TABLE " + schemaName + ".$1");

        // DROP TABLE table ...
        s = s.replaceAll("(?i)^\\s*drop\\s+table\\s+(?:if\\s+exists\\s+)?(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?",
                "DROP TABLE " + schemaName + ".$1");

        // TRUNCATE [TABLE] table ...
        s = s.replaceAll("(?i)^\\s*truncate\\s+(?:table\\s+)?(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?",
                "TRUNCATE TABLE " + schemaName + ".$1");

        // COMMENT ON TABLE table IS ...
        s = s.replaceAll("(?i)^\\s*comment\\s+on\\s+table\\s+(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?\\s+is\\b",
                "comment on table " + schemaName + ".$1 is");

        // COMMENT ON COLUMN table.col IS ...
        s = s.replaceAll("(?i)^\\s*comment\\s+on\\s+column\\s+(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?\\.",
                "comment on column " + schemaName + ".$1.");

        // CREATE VIEW view AS ... / CREATE MATERIALIZED VIEW view AS ...
        s = s.replaceAll("(?i)^\\s*create\\s+(?:materialized\\s+)?view\\s+(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?\\s+as\\b",
                "CREATE VIEW " + schemaName + ".$1 AS");

        // CREATE SEQUENCE seq ... / CREATE SEQUENCE IF NOT EXISTS seq ...
        s = s.replaceAll("(?i)^\\s*create\\s+sequence(\\s+if\\s+not\\s+exists)?\\s+(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?",
                "CREATE SEQUENCE$1 " + schemaName + ".$2");

        // CREATE INDEX idx ON table(col) ...
        // Note: index name itself is not schema-qualified usually, we qualify only the table after ON
        s = s.replaceAll("(?i)^(\\s*create(?:\\s+unique)?\\s+index\\s+\\\"?[A-Za-z_][A-Za-z0-9_]*\\\"?\\s+on\\s+)(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?",
                "$1" + schemaName + ".$2");

        // DROP INDEX [IF EXISTS] idx_name;
        s = s.replaceAll(
                "(?i)^\\s*drop\\s+index\\s+(?:if\\s+exists\\s+)?(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?",
                "DROP INDEX " + schemaName + ".$1"
        );

        // ALTER INDEX idx_name ...
        s = s.replaceAll(
                "(?i)^\\s*alter\\s+index\\s+(?!\\w+\\.)\\\"?([A-Za-z_][A-Za-z0-9_]*)\\\"?\\b",
                "ALTER INDEX " + schemaName + ".$1"
        );

        return s;
    }

    public String modelViewStatement(String schemaName, String stmt, Map<String, String> nameMap, String bkupForExistingView) {
        String trimmedStmt = stmt.trim();
        String lowerStmt = trimmedStmt.toLowerCase();

        boolean isMaterialized = lowerStmt.startsWith("create materialized view")
                || lowerStmt.startsWith("create or replace materialized view");

        boolean isView = lowerStmt.startsWith("create view")
                || lowerStmt.startsWith("create or replace view");

        if (!isView && !isMaterialized) return stmt;

        Pattern pattern = Pattern.compile(
                "(?i)create\\s+(or\\s+replace\\s+)?(materialized\\s+)?view\\s+([\\w\\.\\\"]+)\\s+as"
        );

        Matcher matcher = pattern.matcher(trimmedStmt);
        if (!matcher.find()) return stmt;

        String fullViewName = matcher.group(3).replaceAll("\"", "");

        String viewName;
        if (fullViewName.contains(".")) {
            viewName = fullViewName.split("\\.")[1];
        } else {
            viewName = fullViewName;
        }

        boolean viewExists = isMaterialized
                ? Boolean.TRUE.equals(objectCreationRepository.isExistingMv(schemaName, viewName))
                : Boolean.TRUE.equals(objectCreationRepository.isExistingView(schemaName, viewName));

        // If existing view/MV, fetch definition and attach it to the returned string for caller to consume.
        String backup = null;
        if (viewExists) {
            backup = extractViewDefinition(
                    isMaterialized ? objectCreationRepository.mvDetails(schemaName, viewName)
                            : objectCreationRepository.viewDetails(schemaName, viewName)
            );
            bkupForExistingView = backup;
        }

        String modeledViewName = viewExists ? viewName : mapName(viewName, nameMap);

        // Return modeledName,originalName,backup(definition)
        return schemaName + "." + modeledViewName + "," + schemaName + "." + viewName + "," + (bkupForExistingView == null ? "" : bkupForExistingView);
    }

    private String extractViewDefinition(ViewDetails details) {
        if (details == null) return null;

        return details.getDefinition();
    }

    public String modelCreateSequence(String schemaName, String stmt, Map<String, String> nameMap) {
        String trimmedStmt = stmt.trim();

        // Updated pattern to support both CREATE SEQUENCE and CREATE SEQUENCE IF NOT EXISTS
        Pattern pattern = Pattern.compile(
                "create\\s+sequence(?:\\s+if\\s+not\\s+exists)?\\s+(?:([a-zA-Z0-9_]+)\\.)?([a-zA-Z0-9_]+)",
                Pattern.CASE_INSENSITIVE
        );

        Matcher matcher = pattern.matcher(trimmedStmt);
        if (!matcher.find()) return stmt;

        String sequenceName = matcher.group(2);

        String modeledSequenceName = mapName(sequenceName, nameMap);
        String modeledFullName = schemaName + "." + modeledSequenceName;

        // Extract full match (e.g. "create sequence if not exists schema.seq" or "create sequence seq")
        String originalFullName = matcher.group(1) != null
                ? matcher.group(1) + "." + matcher.group(2)
                : matcher.group(2);

        // Replace the original full name with the modeled full name
        return trimmedStmt.replaceFirst(Pattern.quote(originalFullName), Matcher.quoteReplacement(modeledFullName));
    }


    private boolean matchesDml(String stmt) {
        // Remove any string literals to avoid confusion
        String stmtWithoutStrings = stmt.replaceAll("'([^']|'')*'", "''");
        return dmlPattern.matcher(stmtWithoutStrings).find();
    }

    public String modelCreateTable(
            String schemaName, String stmt, Map<String, String> actlToShortNameMap)
            throws JSQLParserException {

        // Normalize whitespaces
        stmt = stmt.trim().replaceAll("\\s+", " ");

        // === Handle LIKE clause ===
        if (stmt.matches("(?i)CREATE TABLE .*?\\( LIKE .*?\\).*")) {
            Pattern likePattern = Pattern.compile(
                    "CREATE TABLE (.*?) \\( LIKE (.*?)\\s*(INCLUDING .*?)?\\)", Pattern.CASE_INSENSITIVE);
            Matcher matcher = likePattern.matcher(stmt);
            if (matcher.find()) {
                String newTable = matcher.group(1).trim();
                String sourceTable = matcher.group(2).trim();
                String includingClause = matcher.group(3) != null ? matcher.group(3).trim() : "";

                String modeledNewTable = mapName(newTable, actlToShortNameMap);
                String modeledSourceTable = Boolean.TRUE.equals(objectCreationRepository.isExistingTable(schemaName, sourceTable))
                        ? sourceTable
                        : mapName(sourceTable, actlToShortNameMap);

                return "CREATE TABLE " + schemaName + "." + modeledNewTable +
                        " (LIKE " + schemaName + "." + modeledSourceTable +
                        (includingClause.isEmpty() ? "" : " " + includingClause) + ")";
            }
        }

        // === Handle CREATE TABLE ... AS SELECT ... (with or without column list) ===
        if (stmt.matches("(?i)CREATE TABLE\\s+.*?\\s+AS\\s+SELECT\\s+.*")) {
            Pattern pattern = Pattern.compile(
                    "CREATE TABLE\\s+(\\w+)(\\s*\\((.*?)\\))?\\s+AS\\s+(SELECT\\s+.*)", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
            Matcher matcher = pattern.matcher(stmt);
            if (matcher.find()) {
                String newTable = matcher.group(1).trim();
                String columnList = matcher.group(3); // optional
                String selectStmt = matcher.group(4).trim();

                // Parse SELECT to find source table name
                Statement selectStatement = CCJSqlParserUtil.parse(selectStmt);
                if (!(selectStatement instanceof PlainSelect plainSelect)) {
                    throw new IllegalArgumentException("Invalid SELECT in CREATE TABLE ... AS SELECT");
                }


                // Extract and possibly map source table name
                Table sourceTable = (Table) plainSelect.getFromItem();
                String originalSourceTableName = sourceTable.getName();

                boolean isExisting = objectCreationRepository.isExistingTable(schemaName, originalSourceTableName);
                String modeledSourceTableName = isExisting
                        ? originalSourceTableName
                        : mapName(originalSourceTableName, actlToShortNameMap);

                sourceTable.setSchemaName(schemaName);
                sourceTable.setName(modeledSourceTableName);

                // NOTE: To avoid relying on SelectExpressionItem (which is unresolved in your setup),
                // we skip deep column-expression rewriting here and instead rely on string-based
                // column name mapping in the optional column list below.
                // Build final statement
                String modeledNewTable = mapName(newTable, actlToShortNameMap);
                String modeledSelect = plainSelect.toString();

                String modeledColList = (columnList != null)
                        ? Arrays.stream(columnList.split(","))
                        .map(String::trim)
                        .map(col -> mapName(col, actlToShortNameMap))
                        .collect(Collectors.joining(", ", "(", ")"))
                        : "";

                return "CREATE TABLE " + schemaName + "." + modeledNewTable +
                        modeledColList + " AS " + modeledSelect;
            }
        }

        // === Handle INHERITS or PARTITION BY using fallback regex (after parsing base table) ===
        String lowerStmt = stmt.toLowerCase();
        boolean hasInherits = lowerStmt.contains("inherits");

        String partitionClause = null;
        Pattern partitionPattern = Pattern.compile("PARTITION BY\\s+[^()]+\\s*\\(([^)]+)\\)", Pattern.CASE_INSENSITIVE);
        Matcher matcher = partitionPattern.matcher(stmt);
        if (matcher.find()) {
            String fullMatch = matcher.group(0); // whole PARTITION BY clause
            String columnsPart = matcher.group(1); // just the column list
            List<String> partitionCols = Arrays.stream(columnsPart.split(","))
                    .map(String::trim)
                    .map(col ->
                            Arrays.stream(col.split("_"))
                                    .map(word -> actlToShortNameMap.getOrDefault(word.toUpperCase(), word))
                                    .collect(Collectors.joining("_"))
                    )
                    .collect(Collectors.toList());
            String modeledPartitionClause = fullMatch.replace(columnsPart, String.join(", ", partitionCols));
            partitionClause = modeledPartitionClause;
            stmt = stmt.replace(fullMatch, ""); // remove original clause for parser
        }

        // Parse normally using JSQLParser
        Statement parsedStmt = CCJSqlParserUtil.parse(stmt);

        if (!(parsedStmt instanceof CreateTable)) {
            throw new IllegalArgumentException("Not a CREATE TABLE statement");
        }

        CreateTable createTable = (CreateTable) parsedStmt;

        // Map table name
        Table table = createTable.getTable();
        String originalTableName = table.getName();
        table.setSchemaName(schemaName);

        String modeledTableName = mapName(originalTableName, actlToShortNameMap);
        table.setName(modeledTableName);

        // Map columns
        if (createTable.getColumnDefinitions() != null) {
            for (ColumnDefinition colDef : createTable.getColumnDefinitions()) {
                String originalColName = colDef.getColumnName();
                String modeledColName = mapName(originalColName, actlToShortNameMap);
                colDef.setColumnName(modeledColName);
            }
        }

        // Map foreign key references
        List<Index> indexes = createTable.getIndexes();
        if (indexes != null) {
            for (Index index : indexes) {
                if ("FOREIGN KEY".equalsIgnoreCase(index.getType())) {
                    List<String> modeledCols = index.getColumnsNames().stream()
                            .map(col -> mapName(col, actlToShortNameMap))
                            .collect(Collectors.toList());
                    index.setColumnsNames(modeledCols);

                    if (index instanceof ForeignKeyIndex) {
                        ForeignKeyIndex fkIndex = (ForeignKeyIndex) index;
                        String refTableName = fkIndex.getTable().getName();
                        List<String> refColumns = fkIndex.getReferencedColumnNames();

                        boolean isExisting = objectCreationRepository.isExistingTable(schemaName, refTableName);

                        if (!isExisting) {
                            String modeledRefTable = mapName(refTableName, actlToShortNameMap);
                            fkIndex.setTable(new Table(schemaName, modeledRefTable));

                            if (refColumns != null) {
                                List<String> modeledRefCols = refColumns.stream()
                                        .map(col -> mapName(col, actlToShortNameMap))
                                        .collect(Collectors.toList());
                                fkIndex.setReferencedColumnNames(modeledRefCols);
                            }
                        }
                    }
                }
            }
        }

        String modeledSql = createTable.toString();

        modeledSql = modelConstraintName(modeledSql, modeledTableName);

        // === Append INHERITS manually ===
        if (hasInherits) {
            if (matcher.find()) {
                String inheritedTable = matcher.group(1).trim();
                String modeledInherited = Boolean.TRUE.equals(objectCreationRepository.isExistingTable(schemaName, inheritedTable))
                        ? inheritedTable
                        : mapName(inheritedTable, actlToShortNameMap);
                modeledSql += " INHERITS (" + modeledInherited + ")";
            }
        }

        // === Append PARTITION BY manually ===
        if (partitionClause != null) {
            modeledSql += " " + partitionClause;
        }
        return modeledSql;
    }

    private String mapName(String name, Map<String, String> map) {
        return Arrays.stream(name.split("_"))
                .map(part -> map.getOrDefault(part.toUpperCase(), part))
                .collect(Collectors.joining("_"));
    }

    private String modelConstraintName(String finalStmt, String modeledTableName) {

        // Rename PRIMARY KEY constraint: CONSTRAINT <name> PRIMARY KEY
        Pattern pkPattern =
                Pattern.compile("CONSTRAINT\\s+(\\w+)\\s+PRIMARY KEY", Pattern.CASE_INSENSITIVE);
        Matcher pkMatcher = pkPattern.matcher(finalStmt);
        if (pkMatcher.find()) {
            String oldPkName = pkMatcher.group(1);
            String newPkName = "pk_" + modeledTableName;
            finalStmt = finalStmt.replaceFirst(Pattern.quote(oldPkName), newPkName);
        }

        // Rename FOREIGN KEY constraint: CONSTRAINT <name> FOREIGN KEY
        Pattern fkPattern =
                Pattern.compile("CONSTRAINT\\s+(\\w+)\\s+FOREIGN KEY", Pattern.CASE_INSENSITIVE);
        Matcher fkMatcher = fkPattern.matcher(finalStmt);
        int fkIndex = 1;
        while (fkMatcher.find()) {
            String oldFkName = fkMatcher.group(1);
            String newFkName = "fk_" + modeledTableName + (fkIndex > 1 ? "_" + fkIndex : "");
            finalStmt = finalStmt.replaceFirst(Pattern.quote(oldFkName), newFkName);
            fkIndex++;
        }
        return finalStmt;
    }

    private String modelIdentifier(String identifier, Map<String, String> map) {
        return Arrays.stream(identifier.split("_"))
                .map(word -> map.getOrDefault(word.toUpperCase(), word))
                .collect(Collectors.joining("_"));
    }

    private String modelAlterAddColumn(String stmt, Map<String, String> map) {
        Matcher matcher =
                Pattern.compile("(?i)(alter table [a-zA-Z0-9_.]+ add column )([a-zA-Z0-9_]+)(.*)")
                        .matcher(stmt);
        if (matcher.find()) {
            String prefix = matcher.group(1);
            String columnName = matcher.group(2);
            String rest = matcher.group(3);
            String modeledColumn = modelIdentifier(columnName, map);
            return prefix + modeledColumn + rest;
        }
        return stmt;
    }

    public String modelCommentStatement(
            String schemaName,
            String stmt,
            Map<String, String> actlToShortNameMap
    ) {
        String modeledStmt = stmt;
        String stmtUpper = stmt.toUpperCase();

        if (stmtUpper.startsWith("COMMENT ON COLUMN")) {
            // Support both:
            // 1) COMMENT ON COLUMN table.column IS '...'
            // 2) COMMENT ON COLUMN schema.table.column IS '...'
            Pattern pattern = Pattern.compile(
                    "COMMENT ON COLUMN\\s+(?:(\\w+)\\.)?(\\w+)\\.(\\w+)\\s+IS\\s+'([^']+)'\\s*;?",
                    Pattern.CASE_INSENSITIVE
            );
            Matcher matcher = pattern.matcher(stmt.trim());
            if (matcher.find()) {
                String table = matcher.group(2);
                String column = matcher.group(3);
                String comment = matcher.group(4);

                // Requirement: always replace statement schema with request schemaName.
                String effectiveSchema = schemaName;

                // Keep existing/short-name behavior the same, but check existence under effectiveSchema.
                boolean isExisting = objectCreationRepository.isExistingTable(effectiveSchema, table);

                String modeledTable = isExisting
                        ? table
                        : Arrays.stream(table.split("_"))
                        .map(word -> actlToShortNameMap.getOrDefault(word.toUpperCase(), word))
                        .collect(Collectors.joining("_"));

                String modeledColumn = Arrays.stream(column.split("_"))
                        .map(word -> actlToShortNameMap.getOrDefault(word.toUpperCase(), word))
                        .collect(Collectors.joining("_"));

                modeledStmt = String.format(
                        "comment on column %s.%s.%s is '%s';",
                        effectiveSchema, modeledTable, modeledColumn, comment
                );
            }

        } else if (stmtUpper.startsWith("COMMENT ON TABLE")) {
            // Support both:
            // 1) COMMENT ON TABLE table IS '...'
            // 2) COMMENT ON TABLE schema.table IS '...'
            Pattern pattern = Pattern.compile(
                    "COMMENT ON TABLE\\s+(?:(\\w+)\\.)?(\\w+)\\s+IS\\s+'([^']+)'\\s*;?",
                    Pattern.CASE_INSENSITIVE
            );
            Matcher matcher = pattern.matcher(stmt.trim());
            if (matcher.find()) {
                String table = matcher.group(2);
                String comment = matcher.group(3);

                // Requirement: always replace statement schema with request schemaName.
                String effectiveSchema = schemaName;

                boolean isExisting = objectCreationRepository.isExistingTable(effectiveSchema, table);

                String modeledTable = isExisting
                        ? table
                        : Arrays.stream(table.split("_"))
                        .map(word -> actlToShortNameMap.getOrDefault(word.toUpperCase(), word))
                        .collect(Collectors.joining("_"));

                modeledStmt = String.format(
                        "comment on table %s.%s is '%s';",
                        effectiveSchema, modeledTable, comment
                );
            }
        }

        return modeledStmt;
    }

    private String modelIndexStatement(String schema, String stmt, Map<String, String> nameMap) {
        String trimmedStmt = stmt.trim();
        String lowerStmt = trimmedStmt.toLowerCase();


        Pattern pattern = Pattern.compile("(create(?: unique)? index|alter index) (\\w+) on (\\w+\\.?\\w*)\\s*\\(([^)]+)\\)", Pattern.CASE_INSENSITIVE);

        Matcher matcher = pattern.matcher(trimmedStmt);
        if (!matcher.find()) return lowerStmt;

        String action = matcher.group(1).toUpperCase();
        String indexName = matcher.group(2);
        String fullTableName = matcher.group(3).replaceAll("\"", "");
        String columnStr = matcher.group(4);

        String tableName;

        if (fullTableName.contains(".")) {
            String[] parts = fullTableName.split("\\.");
            schema = parts[0];
            tableName = parts[1];
        } else {
            tableName = fullTableName;
        }

        boolean tableExists = objectCreationRepository.isExistingTable(schema, tableName);
        String shortTableName = mapName(tableName, nameMap);
        String modeledTableName = tableExists ? tableName : shortTableName;

        List<String> columns = Arrays.stream(columnStr.split(","))
                .map(String::trim)
                .collect(Collectors.toList());

        List<String> modeledColumns = new ArrayList<>();
        for (String col : columns) {
            boolean existsColumns = objectCreationRepository.isExistingColumn(schema, tableName, col);
            if (!tableExists || !existsColumns) {
                modeledColumns.add(mapName(col, nameMap));
            } else {
                modeledColumns.add(col);
            }
        }

        return String.format("%s %s ON %s.%s (%s);",
                action,
                indexName,
                schema,
                modeledTableName,
                String.join(", ", modeledColumns));
    }

    private String modelCreateView(String stmt, Map<String, String> map) {
        Matcher matcher = Pattern.compile("(?i)create view ([a-zA-Z0-9_.]+)").matcher(stmt);
        if (matcher.find()) {
            String viewName = matcher.group(1);
            String modeledViewName = modelIdentifier(viewName, map);
            return stmt.replace(viewName, modeledViewName);
        }
        return stmt;
    }

    public String modelAlterTableStatement(String schema, String stmt, Map<String, String> nameMap) {
        String trimmedStmt = stmt.trim();
        String[] tokens = trimmedStmt.split("\\s+");
        if (tokens.length < 4) return stmt;

        String fullTableName = tokens[2].replaceAll("\"", "").trim();
        String tableName;

        if (fullTableName.contains(".")) {
            String[] parts = fullTableName.split("\\.");
            tableName = parts[1];
        } else {
            tableName = fullTableName;
        }

        boolean tableExists = objectCreationRepository.isExistingTable(schema, tableName);
        String modeledTableName = tableExists ? tableName : mapName(tableName, nameMap);
        StringBuilder newStmt = new StringBuilder();

        // Start reconstructing the modeled ALTER TABLE statement
        newStmt.append("ALTER TABLE ").append(schema).append(".").append(modeledTableName).append(" ");

        String remaining = trimmedStmt.substring(trimmedStmt.toLowerCase().indexOf("alter table") + ("alter table " + fullTableName).length()).trim();

        // Column operations
        Matcher m;
        if ((m = Pattern.compile("ADD COLUMN (\\w+)", Pattern.CASE_INSENSITIVE).matcher(remaining)).find()) {
            String column = m.group(1);
            String modeledCol = mapName(column, nameMap);
            remaining = remaining.replaceFirst("(?i)ADD COLUMN " + column, "ADD COLUMN " + modeledCol);

        } else if ((m = Pattern.compile("DROP COLUMN (\\w+)", Pattern.CASE_INSENSITIVE).matcher(remaining)).find()) {
            String column = m.group(1);
            String modeledCol = mapName(column, nameMap);
            remaining = remaining.replaceFirst("(?i)DROP COLUMN " + column, "DROP COLUMN " + modeledCol);

        } else if ((m = Pattern.compile("ALTER COLUMN (\\w+)", Pattern.CASE_INSENSITIVE).matcher(remaining)).find()) {
            String column = m.group(1);
            String modeledCol = mapName(column, nameMap);
            remaining = remaining.replaceFirst("(?i)ALTER COLUMN " + column, "ALTER COLUMN " + modeledCol);

        } else if ((m = Pattern.compile("RENAME COLUMN (\\w+) TO (\\w+)", Pattern.CASE_INSENSITIVE).matcher(remaining)).find()) {
            String oldCol = m.group(1);
            String newCol = m.group(2);
            String modeledOldCol = mapName(oldCol, nameMap);
            String modeledNewCol = mapName(newCol, nameMap);
            remaining = remaining.replaceFirst("(?i)RENAME COLUMN " + oldCol + " TO " + newCol,
                    "RENAME COLUMN " + modeledOldCol + " TO " + modeledNewCol);
        }
        // Table rename
        else if ((m = Pattern.compile("RENAME TO (\\w+)", Pattern.CASE_INSENSITIVE).matcher(remaining)).find()) {
            String newTable = m.group(1);
            String modeledNewTable = mapName(newTable, nameMap);
            remaining = remaining.replaceFirst("(?i)RENAME TO " + newTable, "RENAME TO " + modeledNewTable);
        } else if (trimmedStmt.toLowerCase().contains("add constraint")) {
            return modelAlterTableConstraint(schema, stmt, nameMap);
        }
        newStmt.append(remaining);
        return newStmt.toString();
    }

    public String modelAlterTableConstraint(String schemaName, String stmt, Map<String, String> nameMap) {
        String trimmedStmt = stmt.trim();
        // Extract table info
        String[] tokens = trimmedStmt.split("\\s+");
        if (tokens.length < 4) return stmt;

        String fullTableName = tokens[2].replaceAll("\"", "");
        String tableName;

        if (fullTableName.contains(".")) {
            String[] parts = fullTableName.split("\\.");
            tableName = parts[1];
        } else {
            tableName = fullTableName;
        }

        boolean tableExists = objectCreationRepository.isExistingTable(schemaName, tableName);
        String shortTableName = mapName(tableName, nameMap);
        String modeledTableName = tableExists ? tableName : shortTableName;

        // Match ADD CONSTRAINT <name> <constraint_type> (...) with optional REFERENCES etc.
        Pattern constraintPattern = Pattern.compile(
                "ADD CONSTRAINT (\\w+)\\s+(PRIMARY KEY|UNIQUE|FOREIGN KEY|CHECK)\\s*\\(([^)]+)\\)(.*);?",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher matcher = constraintPattern.matcher(trimmedStmt);
        if (!matcher.find()) return stmt;

        String originalConstraintName = matcher.group(1);
        String constraintType = matcher.group(2).toUpperCase();
        String columnsStr = matcher.group(3).trim();
        String extraClause = matcher.group(4).trim(); // e.g., REFERENCES other_table(id)
        List<String> originalColumns = Arrays.stream(columnsStr.split(","))
                .map(String::trim)
                .collect(Collectors.toList());

        // Model column names
        List<String> modeledColumns = new ArrayList<>();
        for (String col : originalColumns) {
            if (!tableExists) {
                modeledColumns.add(mapName(col, nameMap));
            } else {
                boolean exists = objectCreationRepository.isExistingColumn(schemaName, tableName, col);
                modeledColumns.add(exists ? col : mapName(col, nameMap));
            }
        }

        // Constraint name logic
        String modeledConstraintName = switch (constraintType) {
            case "PRIMARY KEY" -> shortTableName + "_pk";
            case "UNIQUE" -> shortTableName + "_" + originalConstraintName + "_uk";
            case "FOREIGN KEY" -> shortTableName + "_" + originalConstraintName + "_fk";
            case "CHECK" -> shortTableName + "_" + originalConstraintName + "_ck";
            default -> shortTableName + "_" + originalConstraintName + "_cs";
        };

        if ("FOREIGN KEY".equals(constraintType) && extraClause.toUpperCase().contains("REFERENCES")) {
            Matcher refMatcher = Pattern.compile("REFERENCES\\s+([\\w.]+)\\s*\\(([^)]+)\\)", Pattern.CASE_INSENSITIVE)
                    .matcher(extraClause);
            if (refMatcher.find()) {
                String refTableFull = refMatcher.group(1);
                String refColumnsStr = refMatcher.group(2);
                String refTable;
                if (refTableFull.contains(".")) {
                    String[] parts = refTableFull.split("\\.");
                    refTable = parts[1];
                } else {
                    refTable = refTableFull;
                }

                boolean refTableExists = objectCreationRepository.isExistingTable(schemaName, refTable);
                String shortRefTable = mapName(refTable, nameMap);
                String modeledRefTable = refTableExists ? refTable : shortRefTable;

                List<String> refColumns = Arrays.stream(refColumnsStr.split(","))
                        .map(String::trim)
                        .collect(Collectors.toList());

                List<String> modeledRefCols = new ArrayList<>();
                for (String col : refColumns) {
                    if (!refTableExists) {
                        modeledRefCols.add(mapName(col, nameMap));
                    } else {
                        boolean existsRefCol = objectCreationRepository.isExistingColumn(schemaName, refTable, col);
                        modeledRefCols.add(existsRefCol ? col : mapName(col, nameMap));
                    }
                }

                extraClause = String.format("REFERENCES %s.%s (%s)",
                        schemaName,
                        modeledRefTable,
                        String.join(", ", modeledRefCols));
            }
        }

        return String.format(
                "ALTER TABLE %s.%s ADD CONSTRAINT %s %s (%s)%s",
                schemaName,
                modeledTableName,
                modeledConstraintName,
                constraintType,
                String.join(", ", modeledColumns),
                extraClause.isEmpty() ? "" : " " + extraClause
        );
    }

}
