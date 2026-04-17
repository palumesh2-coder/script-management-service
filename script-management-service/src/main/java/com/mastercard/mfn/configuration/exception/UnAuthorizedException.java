package com.mastercard.mfn.configuration.exception;

import lombok.Getter;
import lombok.Setter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@Getter
@Setter
@ResponseStatus(HttpStatus.UNAUTHORIZED)
public class UnAuthorizedException extends RuntimeException {

  private final String description;
  private final String reasonCode;
  private final String source;
  private final boolean recoverable;

  public UnAuthorizedException(
      String description, String reasonCode, String source, boolean recoverable) {
    super(reasonCode);
    this.description = description;
    this.reasonCode = reasonCode;
    this.source = source;
    this.recoverable = recoverable;
  }

  public static final String ERROR_DESCRIPTION = "Unauthorized Request";
  public static final String REASON_CODE = "UNAUTHORIZED";
  private static final long serialVersionUID = 5170134262188429344L;
}
