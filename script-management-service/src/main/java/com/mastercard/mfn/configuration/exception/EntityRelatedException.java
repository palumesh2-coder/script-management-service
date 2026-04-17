package com.mastercard.mfn.configuration.exception;

import lombok.Generated;
import org.springframework.http.HttpStatus;

import java.util.Arrays;
import java.util.LinkedList;

public class EntityRelatedException extends BaseException {
  public static final String ENTITY_TYPE_KEY = "entityType";
  public static final String ENTITY_ID_KEY = "entityId";

  public EntityRelatedException(
      final String source,
      final String entityType,
      final String entityId,
      final String reasonCode,
      final String description,
      final HttpStatus httpStatus) {
    super(
        description,
        reasonCode,
        source,
        false,
        new LinkedList<>(
            Arrays.asList(
                new ErrorDetail(ENTITY_TYPE_KEY, entityType),
                new ErrorDetail(ENTITY_ID_KEY, entityId))),
        httpStatus);
  }

  public EntityRelatedException(
      final String entityType,
      final String entityId,
      final String reasonCode,
      final String description,
      final HttpStatus httpStatus) {
    this((String) null, entityType, entityId, reasonCode, description, httpStatus);
  }

  @Override
  public String toString() {
    return "EntityRelatedException{Errors=" + this.errors + '}';
  }

  @Generated
  public EntityRelatedException() {}
}
