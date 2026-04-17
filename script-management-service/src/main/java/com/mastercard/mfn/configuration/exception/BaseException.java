package com.mastercard.mfn.configuration.exception;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.util.StdConverter;
import lombok.Generated;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class BaseException extends RuntimeException {
  private static final long serialVersionUID = 9004075669532810264L;

  @JsonProperty("Errors")
  protected final ErrorList errors;

  @JsonIgnore protected final HttpStatus httpStatus;

  public BaseException() {
    this(new ErrorList(), (HttpStatus) null);
  }

  public BaseException(
      String description,
      String reasonCode,
      String source,
      boolean recoverable,
      List<ErrorDetail> details,
      HttpStatus httpStatus) {
    this(
        new ErrorList(
            new ArrayList<>(
                Collections.singletonList(
                    new Error(
                        description,
                        reasonCode,
                        source,
                        recoverable,
                        details,
                        httpStatus.value())))),
        httpStatus);
  }

  public boolean equals(Object o) {
    if (this == o) {
      return true;
    } else if (o != null && this.getClass() == o.getClass()) {
      BaseException that = (BaseException) o;
      return this.errors.equals(that.errors);
    } else {
      return false;
    }
  }

  public int hashCode() {
    return Objects.hash(this.errors);
  }

  @Override
  public String toString() {
    return "BaseException{Errors=" + this.errors + '}';
  }

  @Override
  public synchronized Throwable fillInStackTrace() {
    return this;
  }

  @Generated
  public static BaseExceptionBuilder builder() {
    return new BaseExceptionBuilder();
  }

  @Generated
  public ErrorList getErrors() {
    return this.errors;
  }

  @Generated
  public HttpStatus getHttpStatus() {
    return this.httpStatus;
  }

  @Generated
  public BaseException(final ErrorList errors, final HttpStatus httpStatus) {
    this.errors = errors;
    this.httpStatus = httpStatus;
  }

  @Generated
  public static class BaseExceptionBuilder {
    @Generated private ErrorList errors;
    @Generated private HttpStatus httpStatus;

    @Generated
    BaseExceptionBuilder() {}

    @Generated
    public BaseExceptionBuilder errors(final ErrorList errors) {
      this.errors = errors;
      return this;
    }

    @Generated
    public BaseExceptionBuilder httpStatus(final HttpStatus httpStatus) {
      this.httpStatus = httpStatus;
      return this;
    }

    @Generated
    public BaseException build() {
      return new BaseException(this.errors, this.httpStatus);
    }

    @Generated
    public String toString() {
      return "BaseException.BaseExceptionBuilder(errors="
          + this.errors
          + ", httpStatus="
          + this.httpStatus
          + ")";
    }
  }

  public static class IntToHttpStatusConvertor extends StdConverter<Integer, HttpStatus> {

    public HttpStatus convert(Integer value) {
      return value == null ? null : HttpStatus.resolve(value);
    }
  }
}
