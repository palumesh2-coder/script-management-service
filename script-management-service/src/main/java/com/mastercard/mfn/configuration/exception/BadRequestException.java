package com.mastercard.mfn.configuration.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.LinkedList;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class BadRequestException extends BaseException {
  public static final String DESCRIPTION = "Bad Request";
  public static final String REASON_CODE = "BAD_REQUEST";
  private static final long serialVersionUID = -2014331174477248440L;

  public BadRequestException(String source) {
    super(DESCRIPTION, REASON_CODE, source, false, new LinkedList<>(), HttpStatus.BAD_REQUEST);
  }

  public BadRequestException(final String source, final String description) {
    super(description, REASON_CODE, source, false, new LinkedList<>(), HttpStatus.BAD_REQUEST);
  }

  public BadRequestException() {
    this((String) null);
  }
}
