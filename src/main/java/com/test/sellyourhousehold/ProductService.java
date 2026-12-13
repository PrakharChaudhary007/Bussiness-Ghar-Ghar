package com.test.sellyourhousehold;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class ProductService {
    private static final String PRODUCT_SELECT = """
            SELECT p.id, p.seller_id, p.title, p.description, p.price, p.category, p.quantity, p.unit,
                   a.name AS seller_name, a.neighborhood, p.image_url, a.latitude, a.longitude,
                   p.best_before, p.created_at
            FROM products p JOIN accounts a ON a.id = p.seller_id
            """;

    private final JdbcTemplate jdbc;

    public ProductService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        seedDemoListings();
    }

    public List<Product> find(String search, String category, Double maxPrice, Double latitude, Double longitude, double radiusKm) {
        String term = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return jdbc.query(PRODUCT_SELECT, this::mapProductRow).stream()
                .filter(product -> term.isEmpty()
                        || (product.title() + " " + product.description() + " " + product.neighborhood())
                        .toLowerCase(Locale.ROOT).contains(term))
                .filter(product -> category == null || category.isBlank() || category.equalsIgnoreCase("All")
                        || product.category().equalsIgnoreCase(category))
                .filter(product -> maxPrice == null || product.price().doubleValue() <= maxPrice)
                .filter(product -> latitude == null || longitude == null
                        || distanceKm(latitude, longitude, product.latitude(), product.longitude()) <= radiusKm)
                .map(product -> product.toProduct(latitude == null || longitude == null ? null
                        : distanceKm(latitude, longitude, product.latitude(), product.longitude())))
                .sorted(Comparator.comparing(Product::createdAt).reversed())
                .toList();
    }

    public List<Product> findBySeller(long sellerId) {
        return jdbc.query(PRODUCT_SELECT + " WHERE p.seller_id = ? ORDER BY p.created_at DESC", this::mapProductRow, sellerId)
                .stream().map(product -> product.toProduct(null)).toList();
    }

    public Product create(ProductRequest request, Account seller) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO products (seller_id, title, description, price, category, quantity, unit, image_url, best_before)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, new String[]{"ID"});
            statement.setLong(1, seller.id());
            statement.setString(2, request.title().trim());
            statement.setString(3, request.description().trim());
            statement.setBigDecimal(4, request.price());
            statement.setString(5, request.category());
            statement.setBigDecimal(6, request.quantity());
            statement.setString(7, request.unit());
            statement.setString(8, request.imageUrl());
            statement.setObject(9, request.bestBefore());
            return statement;
        }, keyHolder);
        Number id = Objects.requireNonNull(keyHolder.getKey(), "New product ID was not returned.");
        return findById(id.longValue());
    }

    public Product findById(long id) {
        return jdbc.queryForObject(PRODUCT_SELECT + " WHERE p.id = ?", this::mapProductRow, id).toProduct(null);
    }

    public String sellerPhone(long productId) {
        List<String> phones = jdbc.query("""
                SELECT a.phone FROM accounts a JOIN products p ON p.seller_id = a.id WHERE p.id = ?
                """, (rs, row) -> rs.getString("phone"), productId);
        if (phones.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product was not found.");
        return phones.get(0);
    }

    public static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double latDistance = Math.toRadians(lat2 - lat1);
        double lonDistance = Math.toRadians(lon2 - lon1);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
        return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private ProductRow mapProductRow(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        var bestBefore = rs.getDate("best_before");
        var createdAt = rs.getTimestamp("created_at");
        return new ProductRow(rs.getLong("id"), rs.getLong("seller_id"), rs.getString("title"),
                rs.getString("description"), rs.getBigDecimal("price"), rs.getString("category"),
                rs.getBigDecimal("quantity"), rs.getString("unit"), rs.getString("seller_name"),
                rs.getString("neighborhood"), rs.getString("image_url"), rs.getDouble("latitude"),
                rs.getDouble("longitude"), bestBefore == null ? null : bestBefore.toLocalDate(),
                createdAt == null ? Instant.now() : createdAt.toInstant());
    }

    private record ProductRow(long id, long sellerId, String title, String description, BigDecimal price,
                              String category, BigDecimal quantity, String unit, String sellerName,
                              String neighborhood, String imageUrl, double latitude, double longitude,
                              LocalDate bestBefore, Instant createdAt) {
        private Product toProduct(Double distance) {
            return new Product(id, sellerId, title, description, price, category, quantity, unit, sellerName,
                    neighborhood, imageUrl, bestBefore, createdAt, distance);
        }
    }

    private void seedDemoListings() {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM products", Integer.class) > 0) return;
        List<DemoListing> demos = List.of(
                new DemoListing("Fresh buffalo milk", "Fresh local buffalo milk. Bring your own clean bottle.", "Dairy", "1.5", "litre", "220", "🥛", "Patan", 27.6734, 85.3250),
                new DemoListing("Homemade buffalo curd", "Creamy, homemade dahi. Made fresh in small batches.", "Dairy", "6", "jar", "180", "🥣", "Boudha", 27.7215, 85.3617),
                new DemoListing("Grandma's tomato pickle", "A tangy family recipe, made with locally grown tomatoes.", "Pantry", "8", "jar", "250", "🫙", "Baneshwor", 27.6915, 85.3420),
                new DemoListing("Handmade wooden side table", "Made from sal wood. A few years old and in lovely shape.", "Furniture", "1", "piece", "2400", "🪑", "Patan", 27.6734, 85.3250),
                new DemoListing("Garden-fresh seasonal greens", "Picked this morning from our little home garden.", "Groceries", "1", "kg", "160", "🥬", "Thamel", 27.7151, 85.3123),
                new DemoListing("Homemade spicy radish pickle", "Traditional fermented mula ko achar. No preservatives.", "Pantry", "5", "jar", "200", "🌶️", "Kirtipur", 27.6780, 85.2770),
                new DemoListing("Handwoven cotton rug", "Soft, colorful rug woven by a local maker. 4 × 6 ft.", "Home & decor", "1", "piece", "3200", "🧶", "Lalitpur", 27.6644, 85.3188),
                new DemoListing("Fresh farm eggs", "Free-range eggs from our family chickens.", "Groceries", "12", "piece", "35", "🥚", "Jhamsikhel", 27.6792, 85.3168)
        );
        for (int i = 0; i < demos.size(); i++) {
            DemoListing demo = demos.get(i);
            String email = "neighbor" + (i + 1) + "@demo.gharghar.local";
            jdbc.update("""
                    INSERT INTO accounts (name, email, password_hash, role, phone, neighborhood, latitude, longitude)
                    VALUES (?, ?, '!demo-listing-account!', 'SELLER', ?, ?, ?, ?)
                    """, "Local neighbor " + (i + 1), email, "9800000000", demo.neighborhood(), demo.latitude(), demo.longitude());
            Long sellerId = jdbc.queryForObject("SELECT id FROM accounts WHERE email = ?", Long.class, email);
            jdbc.update("""
                    INSERT INTO products (seller_id, title, description, price, category, quantity, unit, image_url)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, sellerId, demo.title(), demo.description(), new BigDecimal(demo.price()), demo.category(),
                    new BigDecimal(demo.quantity()), demo.unit(), demo.image());
        }
    }

    private record DemoListing(String title, String description, String category, String quantity, String unit,
                               String price, String image, String neighborhood, double latitude, double longitude) {}

    public record ProductRequest(String title, String description, BigDecimal price, String category,
                                 BigDecimal quantity, String unit, String imageUrl, LocalDate bestBefore) {
        private static final List<String> CATEGORIES = List.of("Groceries", "Dairy", "Pantry", "Furniture", "Kitchen", "Home & decor", "Other");
        private static final List<String> UNITS = List.of("piece", "kg", "g", "litre", "ml", "jar", "pack");

        public String validationError() {
            if (blank(title) || title.trim().length() > 100) return "Add a product name (up to 100 characters).";
            if (blank(description) || description.trim().length() > 1000) return "Add a description (up to 1,000 characters).";
            if (!validPositive(price) || price.compareTo(new BigDecimal("100000000")) > 0) return "Enter a valid price.";
            if (!CATEGORIES.contains(category)) return "Choose a valid category.";
            if (!validPositive(quantity) || quantity.compareTo(new BigDecimal("1000000")) > 0) return "Enter a valid available quantity.";
            if (!UNITS.contains(unit)) return "Choose a valid quantity unit.";
            if (imageUrl == null || !imageUrl.matches("/api/uploads/[a-f0-9-]{36}\\.(png|jpe?g|gif)")) {
                return "Upload a product photo.";
            }
            if (bestBefore != null && bestBefore.isBefore(LocalDate.now())) return "Best-before date cannot be in the past.";
            return null;
        }

        private static boolean validPositive(BigDecimal value) {
            return value != null && value.signum() > 0;
        }

        private static boolean blank(String value) {
            return value == null || value.isBlank();
        }
    }
}
