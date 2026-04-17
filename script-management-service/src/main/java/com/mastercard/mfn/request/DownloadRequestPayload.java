package com.mastercard.mfn.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.validation.annotation.Validated;

import javax.validation.constraints.NotNull;
import java.io.Serializable;
import java.util.Objects;

@Data
public class DownloadRequestPayload implements Serializable  {
  private static final long serialVersionUID = 1L;

  @JsonProperty("schemaName")
  private String schemaName = null;

  @JsonProperty("featureId")
  private String featureId = null;

  @JsonProperty("storyId")
  private String storyId = null;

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
}
