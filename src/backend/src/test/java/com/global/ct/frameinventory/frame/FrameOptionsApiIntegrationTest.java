package com.global.ct.frameinventory.frame;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.global.ct.frameinventory.MariaDbIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "spring.application.name=frame-options-integration-test")
@AutoConfigureMockMvc
class FrameOptionsApiIntegrationTest extends MariaDbIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void servesDomainOptionsAndDistinctStoredLocationSuggestions() throws Exception {
        mvc.perform(get("/api/meta/options"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.statuses", contains("DRAFT", "LIVE", "PENDING", "MAINTENANCE", "BLOCKED")))
                .andExpect(jsonPath("$.displayTypes", contains("CLASSIC", "DIGITAL")))
                .andExpect(jsonPath("$.environments", contains("ROADSIDE", "UNDERGROUND", "RAIL", "AIRPORT")))
                .andExpect(jsonPath("$.sizeClasses", contains("SMALL", "MEDIUM", "LARGE", "EXTRA_LARGE")))
                .andExpect(jsonPath("$.pricingGrades", contains("CORE", "PREMIUM", "PLATINUM")))
                .andExpect(jsonPath("$.formats", hasSize(9)))
                .andExpect(jsonPath("$.formats[2].formatCode").value("6_SHEET"))
                .andExpect(jsonPath("$.formats[2].sizeGroupCode").value("006"))
                .andExpect(jsonPath("$.regions").isEmpty())
                .andExpect(jsonPath("$.towns").isEmpty());

        createDraftWithLocation("""
                {"region":"South","town":"Newport"}
                """);
        createDraftWithLocation("""
                {"region":"South","town":"Newport"}
                """);
        createDraftWithLocation("""
                {"region":"North","town":"Newport"}
                """);
        createDraftWithLocation("""
                {"region":"south","town":"Newport"}
                """);
        createDraftWithLocation("""
                {"region":"South ","town":"Newport "}
                """);
        createDraftWithLocation("""
                {"region":"Wales","town":"  "}
                """);
        createDraftWithLocation("""
                {"region":"  ","town":"Bath"}
                """);
        createDraftWithLocation("""
                {"town":"Bath"}
                """);

        mvc.perform(get("/api/meta/options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions", contains("North", "South", "South ", "Wales", "south")))
                .andExpect(jsonPath("$.towns", hasSize(5)))
                .andExpect(jsonPath("$.towns[0].region").value("North"))
                .andExpect(jsonPath("$.towns[0].town").value("Newport"))
                .andExpect(jsonPath("$.towns[1].region").value("South"))
                .andExpect(jsonPath("$.towns[1].town").value("Newport"))
                .andExpect(jsonPath("$.towns[2].region").value("South "))
                .andExpect(jsonPath("$.towns[2].town").value("Newport "))
                .andExpect(jsonPath("$.towns[3].region").value("south"))
                .andExpect(jsonPath("$.towns[3].town").value("Newport"))
                .andExpect(jsonPath("$.towns[4].region", nullValue()))
                .andExpect(jsonPath("$.towns[4].town").value("Bath"));
    }

    private void createDraftWithLocation(String location) throws Exception {
        mvc.perform(post("/api/frames")
                        .header("X-User", "inventory-operator")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DRAFT","location":%s}
                                """.formatted(location)))
                .andExpect(status().isCreated());
    }
}
