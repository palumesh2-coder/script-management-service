package com.mastercard.mfn.configuration.logging;

import org.springframework.util.StringUtils;

/** Created by E061040 on 23-03-2022. */
public class CommonLogUtil {

  private String message;

  private CommonLogUtil(Builder builder) {
    message = builder.message;
  }

  public static final class Builder {
    private String message;

    public Builder withMessage(String val) {
      message = val;

      return this;
    }

    public CommonLogUtil build() {
      return new CommonLogUtil(this);
    }
  }

  @Override
  public String toString() {

    StringBuilder stringBuilder = new StringBuilder();
    if (StringUtils.hasText(message)) {
      stringBuilder.append(message);
    }

    return stringBuilder.toString();
  }
}
