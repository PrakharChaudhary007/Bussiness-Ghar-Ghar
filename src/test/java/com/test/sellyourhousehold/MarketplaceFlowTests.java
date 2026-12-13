package com.test.sellyourhousehold;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Base64;
import java.util.UUID;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MarketplaceFlowTests {
    @Autowired
    private MockMvc mockMvc;

    @Test
    void buyerAndSellerAccountsHaveDifferentMarketplacePermissions() throws Exception {
        String suffix = UUID.randomUUID().toString();
        MockHttpSession buyerSession = register("buyer-" + suffix + "@test.local", "BUYER");
        MockHttpSession sellerSession = register("seller-" + suffix + "@test.local", "SELLER");

        mockMvc.perform(get("/api/products/1/contact").session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("9800000000"));

        mockMvc.perform(get("/api/products/1/contact").session(sellerSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/products").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Test\",\"description\":\"Test\",\"price\":10,\"category\":\"Dairy\",\"quantity\":1,\"unit\":\"litre\",\"imageUrl\":\"/api/uploads/00000000-0000-0000-0000-000000000000.png\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].phone").doesNotExist())
                .andExpect(jsonPath("$[0].latitude").doesNotExist())
                .andExpect(jsonPath("$[0].longitude").doesNotExist());
    }

    @Test
    void newAccountPasswordsAreNotReturnedAndBadCredentialsAreRejected() throws Exception {
        String email = "account-" + UUID.randomUUID() + "@test.local";
        register(email, "BUYER");
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"incorrect-password\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void correctCredentialsCreateAnAuthenticatedBuyerSession() throws Exception {
        String email = "login-" + UUID.randomUUID() + "@test.local";
        register(email, "BUYER");
        var result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"safe-test-password\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("BUYER"))
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void nearbySearchFiltersByCategoryAndRadius() throws Exception {
        mockMvc.perform(get("/api/products")
                        .param("q", "milk")
                        .param("category", "Dairy")
                        .param("radius", "15")
                        .param("lat", "27.7172")
                        .param("lon", "85.3240"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(1)));
        mockMvc.perform(get("/api/products")
                        .param("radius", "0.1")
                        .param("lat", "27.7172")
                        .param("lon", "85.3240"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void sellersCanUploadPhotosAndPublishStockedProducts() throws Exception {
        MockHttpSession sellerSession = register("seller-" + UUID.randomUUID() + "@test.local", "SELLER");
        byte[] png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/l9sAAAAASUVORK5CYII=");
        var image = new MockMultipartFile("image", "product.png", "image/png", png);
        var upload = mockMvc.perform(multipart("/api/uploads").file(image).session(sellerSession))
                .andExpect(status().isCreated())
                .andReturn();
        String imageUrl = upload.getResponse().getContentAsString().split("\"imageUrl\":\"")[1].split("\"")[0];

        mockMvc.perform(post("/api/products").session(sellerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Fresh buffalo milk",
                                  "description": "Fresh from this morning",
                                  "price": 220,
                                  "category": "Dairy",
                                  "quantity": 3,
                                  "unit": "litre",
                                  "imageUrl": "%s"
                                }
                                """.formatted(imageUrl)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantity").value(3))
                .andExpect(jsonPath("$.unit").value("litre"))
                .andExpect(jsonPath("$.sellerName").value("Neighborhood member"));
        mockMvc.perform(get("/api/products/mine").session(sellerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Fresh buffalo milk"));
    }

    private MockHttpSession register(String email, String role) throws Exception {
        var result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Neighborhood member",
                                  "email": "%s",
                                  "password": "safe-test-password",
                                  "role": "%s",
                                  "phone": "9800000000",
                                  "neighborhood": "Patan",
                                  "latitude": 27.6734,
                                  "longitude": 85.3250
                                }
                                """.formatted(email, role)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value(role))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.phone").value("9800000000"))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
