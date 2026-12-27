package com.kairos.share.security.config;

import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CorsTest.ProbeController.class)
@Import({AuthSecurityConfiguration.class, CorsTest.ProbeController.class})
@TestPropertySource(properties = {
        "kairos.security.cors.allowed-origins=https://app.kairos.test",
        "auth.session.secret=test-secret-test-secret-test-secret",
        "auth.session.issuer=https://auth.kairos.test",
        "auth.session.audience=kairos-api",
        "auth.session.access-token-ttl=2h"
})
class CorsTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void answersThePreflightOfAProtectedRouteToAnAllowedOrigin() throws Exception {
        mockMvc.perform(options("/probe")
                        .header("Origin", "https://app.kairos.test")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://app.kairos.test"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
    }

    @Test
    void rejectsThePreflightOfAnotherOrigin() throws Exception {
        mockMvc.perform(options("/probe")
                        .header("Origin", "https://other.test")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void letsTheClientReadTheUnauthorizedAnswer() throws Exception {
        mockMvc.perform(get("/probe").header("Origin", "https://app.kairos.test"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://app.kairos.test"))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("Location")));
    }

    @RestController
    static class ProbeController {
        @GetMapping("/probe")
        String probe() {
            return "ok";
        }
    }
}
