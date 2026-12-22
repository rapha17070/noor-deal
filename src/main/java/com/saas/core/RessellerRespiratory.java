

   
package com.saas.core;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class RessellerRespiratory {

    private static final String INSERT_ACCOUNT = """
            INSERT INTO reseller_accounts (email, password_hash, account_status)
            VALUES (?, ?, ?)
            RETURNING id, email, password_hash, created_at,
                      account_status, store_name, store_slug
            """;

    private static final String FIND_BY_EMAIL = """
            SELECT id, email, password_hash, created_at,
                   account_status, store_name, store_slug
            FROM reseller_accounts
            WHERE email = ?
            """;
private static final String UPDATE_STOREFRONT = """
        UPDATE reseller_accounts
        SET store_name = ?, store_slug = ?
        WHERE id = ?
        RETURNING id, email, password_hash, created_at,
                  account_status, store_name, store_slug
        """;

private static final String FIND_BY_STORE_SLUG = """
        SELECT id, email, password_hash, created_at,
               account_status, store_name, store_slug
        FROM reseller_accounts
        WHERE store_slug = ?
        """;
    public ResellerAccount createAccount(ResellerAccount account) throws SQLException {
        try (Connection connection = DatabaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(INSERT_ACCOUNT)) {

            statement.setString(1, account.getEmail());
            statement.setString(2, account.getPasswordHash());
            statement.setString(3, account.getAccountStatus());

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return mapAccount(result);
                }
            }

            throw new SQLException("Account creation failed.");
        }
    }

    public ResellerAccount findByEmail(String email) throws SQLException {
        try (Connection connection = DatabaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(FIND_BY_EMAIL)) {

            statement.setString(1, email);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return mapAccount(result);
                }
            }
        }

        return null;
    }
public ResellerAccount updateStorefront(
        long resellerId, String storeName, String storeSlug
) throws SQLException {

    try (Connection connection = DatabaseManager.getConnection();
         PreparedStatement statement = connection.prepareStatement(UPDATE_STOREFRONT)) {

        statement.setString(1, storeName);
        statement.setString(2, storeSlug);
        statement.setLong(3, resellerId);

        try (ResultSet result = statement.executeQuery()) {
            if (result.next()) {
                return mapAccount(result);
            }
        }
    }

    return null;
}

public ResellerAccount findByStoreSlug(String storeSlug) throws SQLException {

    try (Connection connection = DatabaseManager.getConnection();
         PreparedStatement statement = connection.prepareStatement(FIND_BY_STORE_SLUG)) {

        statement.setString(1, storeSlug);

        try (ResultSet result = statement.executeQuery()) {
            if (result.next()) {
                return mapAccount(result);
            }
        }
    }

    return null;
}
    private ResellerAccount mapAccount(ResultSet result) throws SQLException {
        return new ResellerAccount(
                result.getLong("id"),
                result.getString("email"),
                result.getString("password_hash"),
                result.getTimestamp("created_at").toLocalDateTime(),
                result.getString("account_status"),
                result.getString("store_name"),
                result.getString("store_slug")
        );
    }
}
            