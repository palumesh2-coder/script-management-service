package com.mastercard.mfn.repository;

import com.mastercard.mfn.model.ViewDetails;

public interface ObjectCreationRepository {

  public void createDBObject(String dynamicQuery);

  public Boolean isExistingTable(String schemaName, String tableName);

  public Boolean isExistingColumn(String schemaName, String tableName, String columnName);

  public Boolean isExistingMv(String schemaName, String tableName);

  public ViewDetails mvDetails(String schemaName, String mvName);

  public ViewDetails  viewDetails(String schemaName, String tableName);

  public Boolean isExistingView(String schemaName, String v);
}
