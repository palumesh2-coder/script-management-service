package com.mastercard.mfn.repository;

import com.mastercard.mfn.model.ViewDetails;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ObjectCreationRepositoryImpl implements ObjectCreationRepository {

  private final JdbcTemplate jdbcTemplate;

  public ObjectCreationRepositoryImpl(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  @Override
  public void createDBObject(String dynamicQuery) {
    jdbcTemplate.execute(dynamicQuery);
  }

  @Override
  public Boolean isExistingTable(String schemaName, String tableName) {
    String query =
        "SELECT EXISTS ("
            + "SELECT 1 FROM information_schema.tables "
            + "WHERE UPPER(table_schema) = UPPER(?) AND UPPER(table_name) = UPPER(?))";

    return jdbcTemplate.queryForObject(query, Boolean.class, schemaName, tableName);
  }

  @Override
  public Boolean isExistingColumn(String schemaName, String tableName, String columnName) {
    String query =
        "SELECT EXISTS ("
            + "SELECT 1 FROM information_schema.columns "
            + "WHERE UPPER(table_schema) = UPPER(?) AND UPPER(table_name) = UPPER(?) AND UPPER(column_name ) = UPPER(?) )";

    return jdbcTemplate.queryForObject(query, Boolean.class, schemaName, tableName, columnName);
  }

  @Override
  public Boolean isExistingMv(String schemaName, String tableName) {
    String query =
        "SELECT EXISTS ("
            + "SELECT 1 FROM pg_matviews "
            + "WHERE UPPER(schemaname) = UPPER(?) AND UPPER(matviewname) = UPPER(?))";

    return jdbcTemplate.queryForObject(query, Boolean.class, schemaName, tableName);
  }

  public ViewDetails mvDetails(String schemaName, String viewName) {

    String query = """
        SELECT schemaname, matviewname, definition
        FROM pg_matviews
        WHERE UPPER(schemaname) = UPPER(?)
          AND UPPER(matviewname) = UPPER(?)
    """;

    return jdbcTemplate.queryForObject(query,
            (rs, rowNum) -> new ViewDetails(
                    rs.getString("schemaname"),
                    rs.getString("matviewname"),
                    rs.getString("definition")
            ),
            schemaName,
            viewName
    );
  }

  public ViewDetails viewDetails(String schemaName, String viewName) {

    String query = """
        SELECT table_schema, table_name, view_definition
        FROM information_schema.views
        WHERE UPPER(table_schema) = UPPER(?)
          AND UPPER(table_name) = UPPER(?)
    """;

    return jdbcTemplate.queryForObject(query,
            (rs, rowNum) -> new ViewDetails(
                    rs.getString("table_schema"),
                    rs.getString("table_name"),
                    rs.getString("view_definition")
            ),
            schemaName,
            viewName
    );
  }

  @Override
  public Boolean isExistingView(String schemaName, String tableName) {
    String query =
        "SELECT EXISTS ("
            + "SELECT 1 FROM information_schema.views "
            + "WHERE UPPER(table_schema) = UPPER(?) AND UPPER(table_name) = UPPER(?))";

    return jdbcTemplate.queryForObject(query, Boolean.class, schemaName, tableName);
  }
}
