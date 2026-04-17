package com.mastercard.mfn.configuration.logging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Created by E061040 on 23-03-2022. */
public class CommonLoggerFactory {

  private CommonLoggerFactory() {}

  public static CommonLogger getLogger(Class<?> clazz) {
    Logger logger = LoggerFactory.getLogger(clazz);
    return new CommonLogger(logger);
  }
}
