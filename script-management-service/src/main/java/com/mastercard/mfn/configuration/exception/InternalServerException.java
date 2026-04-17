package com.mastercard.mfn.configuration.exception;

public class InternalServerException extends RuntimeException {

  public InternalServerException(String error) {
    super(error);
  }

  public InternalServerException(Throwable e) {
    super(e);
  }
}
