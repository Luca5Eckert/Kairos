package com.kairos.share.limits;

import com.kairos.share.exception.GlobalHandlerException;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.ExceptionHandlerExceptionResolver;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class BodySizeLimitTest {

    private static final int MAX_BYTES = 40;

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private MockMvc mockMvc;
    private boolean handled;

    @BeforeEach
    void setUp() {
        Metrics.addRegistry(meterRegistry);
        ExceptionHandlerExceptionResolver resolver = new ExceptionHandlerExceptionResolver();
        StaticApplicationContext context = new StaticApplicationContext();
        context.registerSingleton("handler", GlobalHandlerException.class);
        resolver.setApplicationContext(context);
        resolver.setMessageConverters(List.of(new JacksonJsonHttpMessageConverter()));
        resolver.afterPropertiesSet();

        mockMvc = standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalHandlerException())
                .addFilters(new BodySizeLimitFilter(MAX_BYTES, resolver))
                .build();
    }

    @AfterEach
    void tearDown() {
        Metrics.removeRegistry(meterRegistry);
    }

    @Test
    void acceptsABodyAtTheLimit() throws Exception {
        mockMvc.perform(post("/probe").contentType(APPLICATION_JSON).content(body(MAX_BYTES)))
                .andExpect(status().isOk());

        assertThat(handled).isTrue();
    }

    @Test
    void rejectsABodyAboveTheLimitBeforeReadingIt() throws Exception {
        mockMvc.perform(post("/probe").contentType(APPLICATION_JSON).content(body(MAX_BYTES + 1)))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.message").value("Limit exceeded"))
                .andExpect(jsonPath("$.description").value("The request body must have at most 40 bytes"));

        assertThat(handled).isFalse();
        assertThat(meterRegistry.get("kairos.requests.rejected").tag("reason", "body").counter().count()).isEqualTo(1);
    }

    @Test
    void rejectsABodyThatDoesNotInformItsSize() throws Exception {
        mockMvc.perform(post("/probe").contentType(APPLICATION_JSON).content(body(MAX_BYTES + 1))
                        .with(request -> new MockHttpServletRequest(request.getServletContext(), "POST", "/probe") {
                            {
                                setContentType("application/json");
                                setContent(body(MAX_BYTES + 1).getBytes(StandardCharsets.UTF_8));
                            }

                            @Override
                            public long getContentLengthLong() {
                                return -1;
                            }
                        }))
                .andExpect(status().is(413));

        assertThat(handled).isFalse();
    }

    @Test
    void doesNotRepeatTheReceivedContentInTheError() throws Exception {
        mockMvc.perform(post("/probe").contentType(APPLICATION_JSON).content("{\"text\": secret-value}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString("secret"))));
    }

    private static String body(int bytes) {
        String empty = "{\"text\":\"\"}";
        return "{\"text\":\"" + "a".repeat(bytes - empty.length()) + "\"}";
    }

    private record Probe(String text) {
    }

    @RestController
    private class ProbeController {
        @PostMapping("/probe")
        void probe(@RequestBody Probe probe) {
            handled = true;
        }
    }
}
