package com.mastercard.mfn.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Data;

import java.io.Serializable;

@Data
public class CreateObjectRequestPayload implements Serializable  {
  private static final long serialVersionUID = 1L;

  @JsonProperty("schemaName")
  private String schemaName = null;

  @JsonProperty("featureId")
  private String featureId = null;

  @JsonProperty("storyId")
  private String storyId = null;

  /**
   * type of scripts
   */
  public enum ScriptTypeEnum {
    DDL("DDL"),
    
    DML("DML");

    private String value;

    ScriptTypeEnum(String value) {
      this.value = value;
    }

    @Override
    @JsonValue
    public String toString() {
      return String.valueOf(value);
    }

    @JsonCreator
    public static ScriptTypeEnum fromValue(String text) {
      for (ScriptTypeEnum b : ScriptTypeEnum.values()) {
        if (String.valueOf(b.value).equals(text)) {
          return b;
        }
      }
      return null;
    }
  }
  @JsonProperty("scriptType")
  private ScriptTypeEnum scriptType = null;

  @JsonProperty("userId")
  private String userId = null;

  @JsonProperty("ddlSqlScript")
  private String ddlSqlScript = null;

  @JsonProperty("dmlSqlScript")
  private String dmlSqlScript = null;

  @JsonProperty("viewOrProcedureBackup")
  private String viewOrProcedureBackup = null;
}
