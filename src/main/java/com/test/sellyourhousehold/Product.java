package com.test.sellyourhousehold;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record Product(
        long id,
        long sellerId,
        String title,
        String description,
        BigDecimal price,
        String category,
        BigDecimal quantity,
        String unit,
        String sellerName,
        String neighborhood,
        String imageUrl,
        LocalDate bestBefore,
        Instant createdAt,
        Double distanceKm
) {
}
