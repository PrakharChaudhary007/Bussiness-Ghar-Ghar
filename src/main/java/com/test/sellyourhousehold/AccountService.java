package com.test.sellyourhousehold;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class AccountService {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public AccountService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Account register(Registration request) {
        String error = request.validationError();
        if (error != null) {
            throw new IllegalArgumentException(error);
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM accounts WHERE email = ?", Integer.class, email) > 0) {
            throw new IllegalArgumentException("An account with that email already exists.");
        }
        String role = request.role().trim().toUpperCase(Locale.ROOT);
        try {
            jdbc.update("""
                    INSERT INTO accounts (name, email, password_hash, role, phone, neighborhood, latitude, longitude)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, request.name().trim(), email, passwordEncoder.encode(request.password()), role,
                    request.phone().trim(), request.neighborhood().trim(), request.latitude(), request.longitude());
        } catch (DuplicateKeyException exception) {
            throw new IllegalArgumentException("An account with that email already exists.", exception);
        }
        return findByEmail(email);
    }

    public Account login(String email, String password) {
        if (email == null || password == null) {
            throw new IllegalArgumentException("Enter your email and password.");
        }
        var matches = jdbc.query("""
                SELECT id, name, email, password_hash, role, phone, neighborhood, latitude, longitude
                FROM accounts WHERE email = ?
                """, (rs, row) -> new LoginRecord(
                new Account(rs.getLong("id"), rs.getString("name"), rs.getString("email"), rs.getString("role"),
                        rs.getString("phone"), rs.getString("neighborhood"), rs.getDouble("latitude"), rs.getDouble("longitude")),
                rs.getString("password_hash")), email.trim().toLowerCase(Locale.ROOT));
        if (matches.isEmpty() || !passwordEncoder.matches(password, matches.get(0).passwordHash())) {
            throw new IllegalArgumentException("Email or password is incorrect.");
        }
        return matches.get(0).account();
    }

    public Account findById(long id) {
        return jdbc.queryForObject("""
                SELECT id, name, email, role, phone, neighborhood, latitude, longitude
                FROM accounts WHERE id = ?
                """, (rs, row) -> new Account(rs.getLong("id"), rs.getString("name"), rs.getString("email"),
                rs.getString("role"), rs.getString("phone"), rs.getString("neighborhood"),
                rs.getDouble("latitude"), rs.getDouble("longitude")), id);
    }

    public Account findByEmail(String email) {
        return jdbc.queryForObject("""
                SELECT id, name, email, role, phone, neighborhood, latitude, longitude
                FROM accounts WHERE email = ?
                """, (rs, row) -> new Account(rs.getLong("id"), rs.getString("name"), rs.getString("email"),
                rs.getString("role"), rs.getString("phone"), rs.getString("neighborhood"),
                rs.getDouble("latitude"), rs.getDouble("longitude")), email);
    }

    private record LoginRecord(Account account, String passwordHash) {}

    public record Registration(String name, String email, String password, String role, String phone,
                               String neighborhood, double latitude, double longitude) {
        public String validationError() {
            if (blank(name) || name.trim().length() > 80) return "Enter your name (up to 80 characters).";
            if (blank(email) || email.length() > 254 || !EMAIL.matcher(email.trim()).matches()) return "Enter a valid email address.";
            if (blank(password) || password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
                return "Password must be at least 8 characters and no more than 72 UTF-8 bytes.";
            }
            if (role == null || !(role.equalsIgnoreCase("SELLER") || role.equalsIgnoreCase("BUYER"))) return "Choose Seller or Buyer.";
            if (blank(phone) || phone.trim().length() > 30) return "Enter a contact phone number.";
            if (blank(neighborhood) || neighborhood.trim().length() > 100) return "Enter your neighborhood.";
            if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90
                    || !Double.isFinite(longitude) || longitude < -180 || longitude > 180) {
                return "Choose a valid location.";
            }
            return null;
        }

        private static boolean blank(String value) {
            return value == null || value.isBlank();
        }
    }
}
