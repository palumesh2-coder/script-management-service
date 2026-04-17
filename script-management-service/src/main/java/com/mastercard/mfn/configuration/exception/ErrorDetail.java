package com.mastercard.mfn.configuration.exception;

import lombok.Generated;

import java.io.Serializable;
import java.util.Objects;

public class ErrorDetail implements Serializable {
  private String name;
  private String value;

  public boolean equals(Object o) {
    if (this == o) {
      return true;
    } else if (o != null && this.getClass() == o.getClass()) {
      ErrorDetail that = (ErrorDetail) o;
      return Objects.equals(this.name, that.name) && Objects.equals(this.value, that.value);
    } else {
      return false;
    }
  }

  public int hashCode() {
    return Objects.hash(this.name, this.value);
  }

  public String toString() {
    return "ErrorDetail{name='" + this.name + '\'' + ", value='" + this.value + '\'' + '}';
  }

  @Generated
  public void setName(final String name) {
    this.name = name;
  }

  @Generated
  public void setValue(final String value) {
    this.value = value;
  }

  @Generated
  public String getName() {
    return this.name;
  }

  @Generated
  public String getValue() {
    return this.value;
  }

  @Generated
  public ErrorDetail() {}

  @Generated
  public ErrorDetail(final String name, final String value) {
    this.name = name;
    this.value = value;
  }
}
