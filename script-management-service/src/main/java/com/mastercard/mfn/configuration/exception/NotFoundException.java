package com.mastercard.mfn.configuration.exception;

import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@NoArgsConstructor
@ResponseStatus(HttpStatus.NOT_FOUND)
@SuppressWarnings("squid:MaximumInheritanceDepth")
public class NotFoundException extends EntityRelatedException {

  public static final String REASON_CODE = "NOT_FOUND_EXCEPTION";
  public static final String DESCRIPTION = "Not found exception";
  private static final long serialVersionUID = 2001541796652466103L;

  public NotFoundException(final String source, final String entityType, final String entityId) {
    super(source, entityType, entityId, REASON_CODE, DESCRIPTION, HttpStatus.NOT_FOUND);
  }

  public NotFoundException(final String entityType, final String entityId) {
    this(null, entityType, entityId);
  }

  @Override
  public String toString() {
    return "NotFoundException{Errors=" + errors + '}';
  }
}
