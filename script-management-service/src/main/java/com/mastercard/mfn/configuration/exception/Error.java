package com.mastercard.mfn.configuration.exception;

import lombok.Generated;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;

public class Error implements Serializable {
  private String description;
  private String reasonCode;
  private String source;
  private boolean recoverable;
  private List<ErrorDetail> details;
  private Integer status;

  public int hashCode() {
    return Objects.hash(
        this.description,
        this.reasonCode,
        this.source,
        this.recoverable,
        this.details,
        this.status);
  }

  public boolean equals(Object o) {
    if (this == o) {
      return true;
    } else if (o != null && this.getClass() == o.getClass()) {
      Error that = (Error) o;
      return this.recoverable == that.recoverable
          && Objects.equals(this.description, that.description)
          && Objects.equals(this.reasonCode, that.reasonCode)
          && Objects.equals(this.source, that.source)
          && Objects.equals(this.details, that.details)
          && Objects.equals(this.status, that.status);
    } else {
      return false;
    }
  }

  public String toString() {
    return "{description='"
        + this.description
        + '\''
        + ", reasonCode='"
        + this.reasonCode
        + '\''
        + ", source='"
        + this.source
        + '\''
        + ", recoverable="
        + this.recoverable
        + ", details="
        + this.details
        + ", httpStatus="
        + this.status
        + '}';
  }

  @Generated
  public String getDescription() {
    return this.description;
  }

  @Generated
  public String getReasonCode() {
    return this.reasonCode;
  }

  @Generated
  public String getSource() {
    return this.source;
  }

  @Generated
  public boolean isRecoverable() {
    return this.recoverable;
  }

  @Generated
  public List<ErrorDetail> getDetails() {
    return this.details;
  }

  @Generated
  public Integer getStatus() {
    return this.status;
  }

  @Generated
  public void setDescription(final String description) {
    this.description = description;
  }

  @Generated
  public void setReasonCode(final String reasonCode) {
    this.reasonCode = reasonCode;
  }

  @Generated
  public void setSource(final String source) {
    this.source = source;
  }

  @Generated
  public void setRecoverable(final boolean recoverable) {
    this.recoverable = recoverable;
  }

  @Generated
  public void setDetails(final List<ErrorDetail> details) {
    this.details = details;
  }

  @Generated
  public void setStatus(final Integer status) {
    this.status = status;
  }

  @Generated
  public Error() {}

  @Generated
  public Error(
      final String description,
      final String reasonCode,
      final String source,
      final boolean recoverable,
      final List<ErrorDetail> details,
      final Integer status) {
    this.description = description;
    this.reasonCode = reasonCode;
    this.source = source;
    this.recoverable = recoverable;
    this.details = details;
    this.status = status;
  }
}
