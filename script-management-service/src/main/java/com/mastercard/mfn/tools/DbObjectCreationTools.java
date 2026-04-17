package com.mastercard.mfn.tools;

import com.mastercard.mfn.configuration.logging.CommonLogUtil;
import com.mastercard.mfn.configuration.logging.CommonLogger;
import com.mastercard.mfn.configuration.logging.CommonLoggerFactory;
import com.mastercard.mfn.request.CreateObjectRequestPayload;
import com.mastercard.mfn.request.DownloadRequestPayload;
import com.mastercard.mfn.service.ObjectCreationService;
import lombok.RequiredArgsConstructor;
import net.sf.jsqlparser.JSQLParserException;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DbObjectCreationTools {

    private static final CommonLogger LOGGER =
            CommonLoggerFactory.getLogger(DbObjectCreationTools.class);

    private static final String STATUS_KEY = "status";
    private static final String MESSAGE_KEY = "message";
    private static final String ERROR_STATUS = "error";
    private static final String ERROR_TYPE_KEY = "errorType";

    private final ObjectCreationService objectCreationService;

    @Tool(
            name = "createDbObject",
            description = """
                    Creates PostgreSQL database objects.
                    Use this tool when user wants to create tables, schemas, indexes, or any DDL operation.
                    Required inputs:
                    - schemaName
                    - featureId
                    - storyId
                    - scriptType (DDL/DML)
                    - ddlSqlScript
                    - userId
                    """
    )
    public Mono<Map<String, Object>> createDbObject( @ToolParam Map<String, Object> input) throws JSQLParserException {

        LOGGER.info("MCP Tool invoked: create_db_object with request: " + input);
        CreateObjectRequestPayload requestPayload = mapToRequest(input);
        return objectCreationService.createNewObject(requestPayload)
                .map(result -> buildSuccessResponse(requestPayload, result))
                .onErrorResume(error -> {
                    LOGGER.error(
                            new CommonLogUtil.Builder()
                                    .withMessage("Error in MCP Tool create_db_object: " + error.getMessage())
                                    .build()
                                    .toString()
                    );
                    return Mono.just(buildErrorResponse(error));
                });
    }

    /**
     * MCP TOOL → Download SQL Script
     */
    @Tool(
            name = "downloadScript",
            description = "Download PostgreSQL script file based on schema, feature, story and type"
    )
    public Mono<byte[]> downloadScript(Map<String, Object> input) {

        DownloadRequestPayload request = mapToDownloadRequest(input);
        return objectCreationService.downloadScript(request);
    }

    private Map<String, Object> buildSuccessResponse(CreateObjectRequestPayload request, String result) {
        Map<String, Object> response = new HashMap<>();
        response.put(STATUS_KEY, "success");
        response.put(MESSAGE_KEY, result);
        response.put("schemaName", request.getSchemaName());
        response.put("featureId", request.getFeatureId());
        response.put("storyId", request.getStoryId());
        return response;
    }

    private Map<String, Object> buildErrorResponse(Throwable error) {
        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put(STATUS_KEY, ERROR_STATUS);
        errorResponse.put(MESSAGE_KEY, error.getMessage());
        errorResponse.put(ERROR_TYPE_KEY, error.getClass().getSimpleName());
        return errorResponse;
    }

    private CreateObjectRequestPayload mapToRequest(Map<String, Object> input) {
        CreateObjectRequestPayload request = new CreateObjectRequestPayload();

        LOGGER.debug("Mapping input map to CreateObjectRequestPayload: " + input);

        // Extract and set required fields from the input map
        if (input.containsKey("schemaName")) {
            request.setSchemaName((String) input.get("schemaName"));
        }

        if (input.containsKey("featureId")) {
            request.setFeatureId((String) input.get("featureId"));
        }

        if (input.containsKey("storyId")) {
            request.setStoryId((String) input.get("storyId"));
        }

        if (input.containsKey("scriptType")) {
            String scriptType = (String) input.get("scriptType");
            request.setScriptType(CreateObjectRequestPayload.ScriptTypeEnum.fromValue(scriptType));
        }

        if (input.containsKey("userId")) {
            request.setUserId((String) input.get("userId"));
        }

        if (input.containsKey("ddlSqlScript")) {
            request.setDdlSqlScript((String) input.get("ddlSqlScript"));
        }

        if (input.containsKey("dmlSqlScript")) {
            request.setDmlSqlScript((String) input.get("dmlSqlScript"));
        }

        LOGGER.debug("Mapped CreateObjectRequestPayload: " + request);

        return request;
    }

    private DownloadRequestPayload mapToDownloadRequest(Map<String, Object> input) {
        DownloadRequestPayload request = new DownloadRequestPayload();

        LOGGER.debug("Mapping input map to DownloadRequestPayload: " + input);

        // Extract and set required fields from the input map
        if (input.containsKey("schemaName")) {
            request.setSchemaName((String) input.get("schemaName"));
        }

        if (input.containsKey("featureId")) {
            request.setFeatureId((String) input.get("featureId"));
        }

        if (input.containsKey("storyId")) {
            request.setStoryId((String) input.get("storyId"));
        }

        if (input.containsKey("scriptType")) {
            String scriptType = (String) input.get("scriptType");
            request.setScriptType(DownloadRequestPayload.ScriptTypeEnum.fromValue(scriptType));
        }

        LOGGER.debug("Mapped DownloadRequestPayload: " + request);

        return request;
    }
}