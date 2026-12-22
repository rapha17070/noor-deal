
   
package com.saas.core;

import java.time.LocalDateTime;

public class ResellerAccount {
    private final long id;
    private final String email;
    private final String passwordHash;
    private final LocalDateTime createdAt;
    private final String accountStatus;
    private final String storeName;
    private final String storeSlug;

    // Existing constructor preserved for authentication compatibility
    public ResellerAccount(long id, String email, String passwordHash,
                           LocalDateTime createdAt, String accountStatus) {
        this(id, email, passwordHash, createdAt, accountStatus, null, null);
    }

    // New constructor includes storefront details
    public ResellerAccount(long id, String email, String passwordHash,
                           LocalDateTime createdAt, String accountStatus,
                           String storeName, String storeSlug) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.createdAt = createdAt;
        this.accountStatus = accountStatus;
        this.storeName = storeName;
        this.storeSlug = storeSlug;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getAccountStatus() {
        return accountStatus;
    }

    public String getStoreName() {
        return storeName;
    }

    public String getStoreSlug() {
        return storeSlug;
    }
}
