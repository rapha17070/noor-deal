package com.saas.core;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record Product(long id, long resellerId, String name, String description,
                      BigDecimal price, int quantity, List<String> sizes,
                      List<String> colors, LocalDateTime createdAt,
                      LocalDateTime updatedAt, List<String> imageUrls) {}
