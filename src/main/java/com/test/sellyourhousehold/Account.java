package com.test.sellyourhousehold;

public record Account(
        long id,
        String name,
        String email,
        String role,
        String phone,
        String neighborhood,
        double latitude,
        double longitude
) {
}
