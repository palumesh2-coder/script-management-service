package com.mastercard.mfn.configuration.logging;

import org.slf4j.Logger;

/** Created by E061040 on 23-03-2022. */
public class CommonLogger {

  private Logger logger;

  public CommonLogger(Logger logger) {
    this.logger = logger;
  }

  public void debug(String msg) {
    logger.debug(msg);
  }

  public void error(String msg) {
    logger.error(msg);
  }

  public void info(String msg) {
    logger.info(msg);
  }

  public void warn(String msg) {
    logger.warn(msg);
  }

  public boolean isDebugEnabled() {
    return logger.isDebugEnabled();
  }
}
