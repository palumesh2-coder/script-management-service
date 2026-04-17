package com.mastercard.mfn.configuration.exception;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Generated;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ErrorList implements Serializable {
  @JsonProperty("Error")
  private final List<Error> error;

  public ErrorList() {
    this.error =
        new ArrayList<>(
            Collections.singletonList(
                new Error(
                    (String) null, (String) null, (String) null, false, null, (Integer) null)));
  }

  @Override
  public String toString() {
    return "{Error=" + this.error + '}';
  }

  @Generated
  public List<Error> getError() {
    return this.error;
  }

  @Generated
  public boolean equals(final Object o) {
    if (o == this) {
      return true;
    } else if (!(o instanceof ErrorList)) {
      return false;
    } else {
      ErrorList other = (ErrorList) o;
      if (!other.canEqual(this)) {
        return false;
      } else {
        Object thisError = this.getError();
        Object otherError = other.getError();
        if (thisError == null) {
          if (otherError != null) {
            return false;
          }
        } else if (!thisError.equals(otherError)) {
          return false;
        }

        return true;
      }
    }
  }

  @Generated
  protected boolean canEqual(final Object other) {
    return other instanceof ErrorList;
  }

  @Generated
  public int hashCode() {
    int result = 1;
    Object thisError = this.getError();
    result = result * 59 + (thisError == null ? 43 : thisError.hashCode());
    return result;
  }

  @Generated
  public ErrorList(final List<Error> error) {
    this.error = error;
  }
}
