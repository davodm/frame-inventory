package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import com.global.ct.frameinventory.importing.CsvHeaderValidationException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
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
        mvc.perform(get("/api/test-failure").header("X-Request-ID", "operator-request-42"))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string("X-Request-ID", "operator-request-42"))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("An unexpected error prevented the request from completing."))
                .andExpect(jsonPath("$.instance").value("/api/test-failure"))
                .andExpect(jsonPath("$.traceId").value("operator-request-42"))
                .andExpect(jsonPath("$.exception").doesNotExist());
        assertThat(logs.getAll()).contains("Unexpected API failure", "operator-request-42")
                .doesNotContain("Private failure details");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void returnsCsvHeaderFailuresAsUnprocessableContent() throws Exception {
        var response = mvc.perform(get("/api/test-csv-header-failure"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("CSV_HEADER_INVALID"))
                .andExpect(jsonPath("$.errors[0].field").value("unexpected"))
                .andExpect(jsonPath("$.errors[0].code").value("UNKNOWN_HEADER"))
                .andExpect(jsonPath("$.errors[0].message").value("Header is not supported"))
                .andReturn().getResponse();
        String requestId = response.getHeader("X-Request-ID");
        assertThat(requestId).matches("[0-9a-f-]{36}");
        assertThat(com.jayway.jsonpath.JsonPath.<String>read(response.getContentAsString(), "$.traceId"))
                .isEqualTo(requestId);
    }

    @Test
    void replacesAnUnsafeRequestIdAndEchoesTheNewIdOnSuccess() throws Exception {
        mvc.perform(get("/api/health").header("X-Request-ID", "untrusted value"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-ID", org.hamcrest.Matchers.matchesPattern("[0-9a-f-]{36}")));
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

        @GetMapping("/api/test-csv-header-failure")
        void csvHeaderFailure() {
            throw new CsvHeaderValidationException(List.of(
                    new CsvHeaderValidationException.HeaderIssue(
                            "unexpected", "UNKNOWN_HEADER", "Header is not supported")));
        }
    }
}
