package com.mastercard.mfn.configuration.exception;

import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.Arrays;
import java.util.LinkedList;

@NoArgsConstructor
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class UnProcessableEntityException extends BaseException {
  public static final String REASON_CODE = "UNPROCESSABLE_ENTITY";
  public static final String DESCRIPTION = "Unprocessable entity";
  public static final String ENTITY_TYPE_KEY = "entityType";
  public static final String ENTITY_ID_KEY = "entityId";

  public UnProcessableEntityException(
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
        HttpStatus.UNPROCESSABLE_ENTITY);
  }

  public UnProcessableEntityException(final String entityType, final String entityId) {
    this(null, entityType, entityId);
  }

  @Override
  public String toString() {
    return "UnprocessableEntityException{Errors=" + errors + '}';
  }
}
