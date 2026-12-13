package com.test.sellyourhousehold;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ProductController {
    private final ProductService productService;
    private final UploadService uploads;
    private final AuthController auth;

    public ProductController(ProductService productService, UploadService uploads, AuthController auth) {
        this.productService = productService;
        this.uploads = uploads;
        this.auth = auth;
    }

    @GetMapping("/products")
    public List<Product> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Double maxPrice,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lon,
            @RequestParam(defaultValue = "15") double radius
    ) {
        if (!Double.isFinite(radius) || radius <= 0 || radius > 100) {
            throw new IllegalArgumentException("Radius must be between 0 and 100 km.");
        }
        if ((lat == null) != (lon == null)
                || (lat != null && (!Double.isFinite(lat) || lat < -90 || lat > 90
                || !Double.isFinite(lon) || lon < -180 || lon > 180))) {
            throw new IllegalArgumentException("Provide valid latitude and longitude together.");
        }
        if (maxPrice != null && (!Double.isFinite(maxPrice) || maxPrice < 0)) {
            throw new IllegalArgumentException("Maximum price must be zero or more.");
        }
        return productService.find(q, category, maxPrice, lat, lon, radius);
    }

    @GetMapping("/products/mine")
    public List<Product> mine(HttpServletRequest request) {
        Account account = requireAccount(request, "SELLER");
        return productService.findBySeller(account.id());
    }

    @PostMapping("/products")
    public ResponseEntity<?> create(@RequestBody ProductService.ProductRequest product, HttpServletRequest request) {
        Account seller = requireAccount(request, "SELLER");
        String error = product.validationError();
        if (error != null) {
            return ResponseEntity.badRequest().body(Map.of("message", error));
        }
        uploads.locate(product.imageUrl().substring("/api/uploads/".length()));
        return ResponseEntity.status(HttpStatus.CREATED).body(productService.create(product, seller));
    }

    @PostMapping(value = "/uploads", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, String>> upload(@RequestParam("image") MultipartFile image, HttpServletRequest request) {
        requireAccount(request, "SELLER");
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("imageUrl", uploads.store(image)));
    }

    @GetMapping("/uploads/{filename:.+}")
    public ResponseEntity<Resource> image(@PathVariable String filename) {
        var path = uploads.locate(filename);
        try {
            String contentType = Files.probeContentType(path);
            MediaType mediaType = contentType == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(contentType);
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .header("X-Content-Type-Options", "nosniff")
                    .body(new FileSystemResource(path));
        } catch (java.io.IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "The photo could not be read.", exception);
        }
    }

    @GetMapping("/products/{id}/contact")
    public Map<String, String> contact(@PathVariable long id, HttpServletRequest request) {
        requireAccount(request, "BUYER");
        return Map.of("phone", productService.sellerPhone(id));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalidRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(Map.of("message", exception.getMessage()));
    }

    private Account requireAccount(HttpServletRequest request, String role) {
        Account account = auth.accountFrom(request);
        if (account == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please sign in first.");
        if (!account.role().equals(role)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, role.equals("SELLER")
                ? "A seller account is required to list products." : "A buyer account is required to contact sellers.");
        return account;
    }
}
