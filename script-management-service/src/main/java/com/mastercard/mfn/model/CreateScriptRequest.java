package com.mastercard.mfn.model;

import lombok.Data;

@Data
public class CreateScriptRequest {
    private String schemaName;
    private String featureId;
    private String storyId;
    private String scriptType;  // DDL or DML
    private String userId;
    private String ddlSqlScript;
    private String ddlAction;   // CREATE, ALTER, DROP, etc.
}