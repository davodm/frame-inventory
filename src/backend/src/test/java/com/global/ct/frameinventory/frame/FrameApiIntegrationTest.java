package com.global.ct.frameinventory.frame;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.global.ct.frameinventory.MariaDbIntegrationTest;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class FrameApiIntegrationTest extends MariaDbIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FrameStore frameStore;

    @Test
    void createsAndFetchesAnAttributedDraft() throws Exception {
        MvcResult created = mvc.perform(post("/api/frames")
                        .header("X-User", "inventory-operator")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DRAFT"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.externalReferences").isEmpty())
                .andExpect(jsonPath("$.linkedFrameIds").isEmpty())
                .andReturn();

        long frameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("frameId").longValue();
        assertThat(frameId).isGreaterThanOrEqualTo(3_000_000_000L);
        String location = "/api/frames/" + frameId;
        String etag = "\"frame-" + frameId + "-v0\"";
        assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(location);
        assertThat(created.getResponse().getHeader(HttpHeaders.ETAG)).isEqualTo(etag);

        mvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, etag))
                .andExpect(content().string(created.getResponse().getContentAsString()));

        assertThat(frameStore.findHistory(frameId)).singleElement().satisfies(change -> {
            assertThat(change.type()).isEqualTo(FrameChangeType.CREATED);
            assertThat(change.source()).isEqualTo(FrameChangeSource.UI);
            assertThat(change.actor()).isEqualTo("inventory-operator");
            assertThat(change.frameVersion()).isZero();
        });
    }

    @Test
    void roundTripsAPopulatedDraftWithItsDerivedFormat() throws Exception {
        MvcResult created = mvc.perform(post("/api/frames")
                        .header("X-User", "inventory-operator")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "Frame above the concourse",
                                  "status": "DRAFT",
                                  "location": {
                                    "siteNo": "0159",
                                    "inventorySiteNo": 1442,
                                    "siteName": "Waterloo",
                                    "address": "Concourse",
                                    "region": "London",
                                    "countryCode": "UK",
                                    "town": "London",
                                    "postcode": "SE1 8SW",
                                    "coordinates": {"latitude": 51.5036, "longitude": -0.1143},
                                    "environment": "RAIL",
                                    "distanceToClosestSchool": 190,
                                    "panelNumber": "01"
                                  },
                                  "format": {
                                    "formatCode": "6_SHEET",
                                    "displayType": "DIGITAL",
                                    "illuminationTypeId": 2,
                                    "numberOfSlots": 6,
                                    "sizeCode": "D06",
                                    "aspectRatioCode": "D6LT",
                                    "pixelHeight": 1920,
                                    "pixelWidth": 1080,
                                    "sizeClass": "SMALL"
                                  },
                                  "commercial": {
                                    "impactWeight": 0.2171,
                                    "productionRateCard": 125.5,
                                    "pricingGrade": "CORE",
                                    "premium": false
                                  },
                                  "externalReferences": [
                                    {"system": "PRICING", "type": "PRICE_ENTITY", "value": "RSINL"},
                                    {"system": "BROADSIGN", "type": "DISPLAY_UNIT", "value": "Ab-001"}
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.location.siteNo").value("0159"))
                .andExpect(jsonPath("$.location.panelNumber").value("01"))
                .andExpect(jsonPath("$.location.coordinates.latitude").value(51.5036))
                .andExpect(jsonPath("$.location.coordinates.longitude").value(-0.1143))
                .andExpect(jsonPath("$.format.sizeGroupCode").value("006"))
                .andExpect(jsonPath("$.commercial.productionRateCard").value(125.5))
                .andExpect(jsonPath("$.commercial.premium").value(false))
                .andExpect(jsonPath("$.externalReferences[0].value").value("Ab-001"))
                .andReturn();

        String response = created.getResponse().getContentAsString();
        var body = objectMapper.readTree(response);
        Instant createdAt = Instant.parse(body.get("createdAt").asText());
        assertThat(body.get("updatedAt").asText()).isEqualTo(body.get("createdAt").asText());
        assertThat(frameStore.findHistory(body.get("frameId").longValue()))
                .singleElement().satisfies(change -> {
                    assertThat(change.changedAt()).isEqualTo(createdAt);
                    assertThat(change.fieldChanges()).containsExactlyInAnyOrder(
                            initial("description", "Frame above the concourse"),
                            initial("status", "DRAFT"),
                            initial("location.siteNo", "0159"),
                            initial("location.inventorySiteNo", "1442"),
                            initial("location.siteName", "Waterloo"),
                            initial("location.address", "Concourse"),
                            initial("location.region", "London"),
                            initial("location.countryCode", "UK"),
                            initial("location.town", "London"),
                            initial("location.postcode", "SE1 8SW"),
                            initial("location.coordinates.latitude", "51.5036"),
                            initial("location.coordinates.longitude", "-0.1143"),
                            initial("location.environment", "RAIL"),
                            initial("location.distanceToClosestSchool", "190"),
                            initial("location.panelNumber", "01"),
                            initial("format.formatCode", "6_SHEET"),
                            initial("format.displayType", "DIGITAL"),
                            initial("format.illuminationTypeId", "2"),
                            initial("format.numberOfSlots", "6"),
                            initial("format.sizeCode", "D06"),
                            initial("format.aspectRatioCode", "D6LT"),
                            initial("format.pixelHeight", "1920"),
                            initial("format.pixelWidth", "1080"),
                            initial("format.sizeClass", "SMALL"),
                            initial("commercial.impactWeight", "0.2171"),
                            initial("commercial.productionRateCard", "125.50"),
                            initial("commercial.pricingGrade", "CORE"),
                            initial("commercial.premium", "false"),
                            initial("externalReferences.BROADSIGN.DISPLAY_UNIT", "Ab-001"),
                            initial("externalReferences.PRICING.PRICE_ENTITY", "RSINL"));
                });

        mvc.perform(get(created.getResponse().getHeader(HttpHeaders.LOCATION)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, created.getResponse().getHeader(HttpHeaders.ETAG)))
                .andExpect(content().string(response));
    }

    private static FieldChange initial(String field, String value) {
        return new FieldChange(field, null, value);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {} | status | REQUIRED
            {"status":"LIVE"} | status | DRAFT_REQUIRED
            {"status":"DRAFT","location":{"coordinates":{"latitude":51}}} | location.coordinates.longitude | REQUIRED
            {"status":"DRAFT","location":{"coordinates":{"latitude":91,"longitude":0}}} | location.coordinates.latitude | OUT_OF_RANGE
            {"status":"DRAFT","location":{"panelNumber":"00001"}} | location.panelNumber | INVALID_LENGTH
            {"status":"DRAFT","location":{"countryCode":"U "}} | location.countryCode | INVALID_VALUE
            {"status":"DRAFT","format":{"illuminationTypeId":4}} | format.illuminationTypeId | OUT_OF_RANGE
            {"status":"DRAFT","format":{"illuminationTypeId":256}} | format.illuminationTypeId | OUT_OF_RANGE
            {"status":"DRAFT","format":{"numberOfSlots":32768}} | format.numberOfSlots | OUT_OF_RANGE
            {"status":"DRAFT","format":{"pixelWidth":2147483648}} | format.pixelWidth | OUT_OF_RANGE
            {"status":"DRAFT","location":{"inventorySiteNo":9223372036854775808}} | location.inventorySiteNo | OUT_OF_RANGE
            {"status":"DRAFT","format":{"formatCode":"NO_SUCH_FORMAT"}} | format.formatCode | UNKNOWN_FORMAT
            {"status":"DRAFT","format":{"formatCode":"6_SHEET "}} | format.formatCode | UNKNOWN_FORMAT
            {"status":"DRAFT","format":{"formatCode":"6_sheet"}} | format.formatCode | UNKNOWN_FORMAT
            {"status":"DRAFT","commercial":{"impactWeight":1.23456}} | commercial.impactWeight | INVALID_PRECISION
            {"status":"DRAFT","commercial":{"impactWeight":1e2147483647}} | commercial.impactWeight | INVALID_PRECISION
            {"status":"DRAFT","externalReferences":[{"system":"PRICING","type":"FRAME","value":"A"}]} | externalReferences[0].type | INVALID_REFERENCE_KIND
            {"status":"DRAFT","externalReferences":[{"system":"PRICING","type":"PRICE_ENTITY","value":" "}]} | externalReferences[0].value | REQUIRED
            {"status":"DRAFT","externalReferences":[{"system":"PRICING","type":"PRICE_ENTITY","value":"\u2003"}]} | externalReferences[0].value | REQUIRED
            {"status":"DRAFT","externalReferences":[{"system":"PRICING","type":"PRICE_ENTITY","value":"A"},{"system":"PRICING","type":"PRICE_ENTITY","value":"B"}]} | externalReferences[1].type | DUPLICATE_REFERENCE_KIND
            """)
    void reportsAFieldErrorForInvalidFrameState(String body, String field, String code) throws Exception {
        mvc.perform(post("/api/frames")
                        .header("X-User", "inventory-operator")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("urn:frame-inventory:problem:validation-failed"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.detail").isString())
                .andExpect(jsonPath("$.instance").value("/api/frames"))
                .andExpect(jsonPath("$.code").value("FRAME_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].code").value(code))
                .andExpect(jsonPath("$.errors[0].message").isString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{",
        "{\"status\":\"draft\"}",
        "{\"status\":\" DRAFT \"}",
        "{\"status\":\"DRAFT\",\"format\":{\"displayType\":\" DIGITAL \"}}",
        "{\"status\":0}",
        "{\"status\":\"DRAFT\",\"frameId\":123}",
        "{\"status\":\"DRAFT\",\"description\":123}",
        "{\"status\":\"DRAFT\",\"format\":{\"numberOfSlots\":1.5}}",
        "{\"status\":\"DRAFT\",\"format\":{\"numberOfSlots\":\"6\"}}",
        "{\"status\":\"DRAFT\",\"commercial\":{\"premium\":1}}",
        "{\"status\":\"DRAFT\",\"location\":{\"siteNo\":true}}",
        "{\"status\":\"DRAFT\",\"format\":{\"sizeGroupCode\":\"006\"}}",
        "{\"status\":\"DRAFT\"} {}"
    })
    void rejectsMalformedOrCoercedJson(String body) throws Exception {
        mvc.perform(post("/api/frames")
                        .header("X-User", "inventory-operator")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.instance").value("/api/frames"))
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @ParameterizedTest
    @MethodSource("invalidActors")
    void requiresValidAttributionOnCreate(String actor) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/frames")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"status":"DRAFT"}
                        """);
        if (actor != null) {
            request.header("X-User", actor);
        }
        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ACTOR_REQUIRED"));
    }

    private static Stream<String> invalidActors() {
        return Stream.of(null, "", "   ", "\u2003", "a".repeat(129));
    }

    @Test
    void rejectsMultipleActorHeaders() throws Exception {
        mvc.perform(post("/api/frames")
                        .header("X-User", "operator-a", "operator-b")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DRAFT"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACTOR_REQUIRED"));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            0, 400, INVALID_PARAMETER
            -5, 400, INVALID_PARAMETER
            nonsense, 400, INVALID_PARAMETER
            9223372036854775808, 400, INVALID_PARAMETER
            9223372036854775807, 404, FRAME_NOT_FOUND
            """)
    void distinguishesInvalidAndAbsentFrameIds(String frameId, int statusCode, String code)
            throws Exception {
        mvc.perform(get("/api/frames/{frameId}", frameId))
                .andExpect(status().is(statusCode))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.instance").value("/api/frames/" + frameId))
                .andExpect(jsonPath("$.code").value(code));
    }
}
