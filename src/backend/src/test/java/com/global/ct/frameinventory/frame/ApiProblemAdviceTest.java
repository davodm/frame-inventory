package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(properties = "debug=true")
@AutoConfigureMockMvc
@Import(ApiProblemAdviceTest.ProbeConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class ApiProblemAdviceTest extends MariaDbIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void keepsUnexpectedFailureDetailsOutOfTheProblemResponseAndLogs(CapturedOutput logs) throws Exception {
        mvc.perform(get("/api/test-failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("An unexpected error prevented the request from completing."))
                .andExpect(jsonPath("$.instance").value("/api/test-failure"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.exception").doesNotExist());
        assertThat(logs.getAll()).contains("Unexpected API failure").doesNotContain("Private failure details");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeConfiguration {

        @Bean
        FailingEndpoint failingEndpoint() {
            return new FailingEndpoint();
        }
    }

    @RestController
    @TestComponent
    static class FailingEndpoint {

        @GetMapping("/api/test-failure")
        void fail() {
            throw new IllegalStateException("Private failure details");
        }
    }
}
