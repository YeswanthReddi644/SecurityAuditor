package com.securityauditor.controller;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class PrScanTestController {

    public ResultSet searchUser(Statement statement, String username)
            throws SQLException {

        // Intentionally vulnerable: SQL Injection test for Semgrep
        String query = "SELECT * FROM users WHERE username = '" + username + "'";

        return statement.executeQuery(query);
    }
}
