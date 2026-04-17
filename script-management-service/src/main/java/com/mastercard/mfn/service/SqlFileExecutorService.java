package com.mastercard.mfn.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

@Service
public class SqlFileExecutorService {

  private final DataSource dataSource;

  @Autowired
  public SqlFileExecutorService(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  public void executeSqlFile(String sqlFilePath) throws IOException, SQLException {
    // Load the file from classpath
    InputStream inputStream = getClass().getClassLoader().getResourceAsStream(sqlFilePath);
    if (inputStream == null) {
      throw new FileNotFoundException("SQL file not found: " + sqlFilePath);
    }

    String sql = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);

    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {

      String[] queries = sql.split(";");
      for (String query : queries) {
        query = query.trim();
        if (!query.isEmpty()) {
          statement.executeUpdate(query);
        }
      }
    }
  }
}
