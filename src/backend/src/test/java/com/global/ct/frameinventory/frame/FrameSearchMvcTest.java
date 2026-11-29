package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.global.ct.frameinventory.common.CurrentUser;
import com.global.ct.frameinventory.frame.search.SearchPort;
import com.global.ct.frameinventory.frame.search.SearchUnavailableException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(FrameController.class)
@Import({FrameSearchService.class, FrameSearchMvcTest.Metrics.class})
class FrameSearchMvcTest {

    @Autowired private MockMvc mvc;
    @Autowired private SimpleMeterRegistry metrics;
    @MockitoBean private FrameService frames;
    @MockitoBean private CurrentUser currentUser;
    @MockitoBean private SearchPort search;

    @Test
    void returnsSummariesTotalsCursorAndFacetCounts() throws Exception {
        long initialSearches = metrics.timer("frame.search.duration").count();
        when(search.search(any())).thenAnswer(invocation -> {
            SearchPort.Criteria criteria = invocation.getArgument(0);
            assertThat(criteria.sort()).isEqualTo(SearchPort.Sort.RELEVANCE);
            assertThat(criteria.limit()).isEqualTo(50);
            assertThat(criteria.environments()).containsExactlyInAnyOrder(FrameEnvironment.RAIL, FrameEnvironment.AIRPORT);
            return new SearchPort.Page(List.of(new SearchPort.Summary(3_000_000_001L, null, FrameStatus.DRAFT,
                    "Waterloo", null, "London", "London", "SE1 8SW", FrameEnvironment.RAIL, null, null,
                    null, Instant.parse("2026-11-29T09:00:00Z"), 0)), 51, criteria.limit(), "next-page",
                    new SearchPort.Facets(Map.of("RAIL", 51L), Map.of("London", 51L), Map.of("DRAFT", 51L), Map.of()));
        });

        mvc.perform(get("/api/frames").param("q", "Waterloo").param("environment", "RAIL", "AIRPORT"))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items[0].frameId").value(3_000_000_001L))
                .andExpect(jsonPath("$.items[0].siteName").value("Waterloo"))
                .andExpect(jsonPath("$.total").value(51)).andExpect(jsonPath("$.limit").value(50))
                .andExpect(jsonPath("$.nextCursor").value("next-page"))
                .andExpect(jsonPath("$.facets.region.London").value(51));
        assertThat(metrics.timer("frame.search.duration").count()).isEqualTo(initialSearches + 1);
    }

    @Test
    void reportsSearchFailureOnceWithoutExposingTheCause() throws Exception {
        when(search.search(any())).thenThrow(new SearchUnavailableException(new IllegalStateException("upstream details")));
        double before = metrics.counter("frame.search.unavailable").count();
        long initialSearches = metrics.timer("frame.search.duration").count();

        mvc.perform(get("/api/frames"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Search is temporarily unavailable"))
                .andExpect(jsonPath("$.code").value("SEARCH_UNAVAILABLE"))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("upstream"))));

        assertThat(metrics.counter("frame.search.unavailable").count()).isEqualTo(before + 1);
        assertThat(metrics.timer("frame.search.duration").count()).isEqualTo(initialSearches + 1);
    }

    @Test
    void rejectsInvalidQueryParameters() throws Exception {
        mvc.perform(get("/api/frames").param("limit", "101"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
        mvc.perform(get("/api/frames").param("sort", "region:desc"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("sort"));
        mvc.perform(get("/api/frames").param("minSchoolDistance", "200").param("maxSchoolDistance", "100"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("maxSchoolDistance"));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Metrics {
        @Bean
        SimpleMeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }
}
