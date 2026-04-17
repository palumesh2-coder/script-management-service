package com.mastercard.mfn.configuration.exception;

import lombok.Generated;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.Arrays;
import java.util.LinkedList;

@ResponseStatus(HttpStatus.CONFLICT)
public class DuplicateEntityException extends BaseException {
  public static final String REASON_CODE = "DUPLICATE_ENTITY_ERROR";
  public static final String DESCRIPTION = "Entity already exists";
  private static final long serialVersionUID = 1617070432983276751L;
  public static final String ENTITY_TYPE_KEY = "entityType";
  public static final String ENTITY_ID_KEY = "entityId";

  public DuplicateEntityException(
      final String source, final String entityType, final String entityId) {
    super(
        DESCRIPTION,
        REASON_CODE,
        source,
        false,
        new LinkedList<>(
            Arrays.asList(
                new ErrorDetail(ENTITY_TYPE_KEY, entityType),
                new ErrorDetail(ENTITY_ID_KEY, entityId))),
        HttpStatus.CONFLICT);
  }

  public DuplicateEntityException(final String entityType, final String entityId) {
    this(null, entityType, entityId);
  }

  public DuplicateEntityException(
      final String source,
      final String entityType,
      final String entityId,
      final String description) {
    super(
        description,
        REASON_CODE,
        source,
        false,
        new LinkedList<>(
            Arrays.asList(
                new ErrorDetail(ENTITY_TYPE_KEY, entityType),
                new ErrorDetail(ENTITY_ID_KEY, entityId))),
        HttpStatus.CONFLICT);
  }

  @Generated
  public DuplicateEntityException() {}
}
