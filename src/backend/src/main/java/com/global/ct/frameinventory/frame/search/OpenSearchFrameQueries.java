package com.global.ct.frameinventory.frame.search;

import static org.opensearch.client.opensearch._types.SortOrder.Asc;
import static org.opensearch.client.opensearch._types.SortOrder.Desc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.SortOrder;
import org.opensearch.client.opensearch._types.aggregations.Aggregation;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch._types.query_dsl.TextQueryType;

final class OpenSearchFrameQueries {

    static final int REGION_BATCH = 256;
    static final List<String> FACETS = List.of("environment", "region", "status", "type");
    private static final List<String> TEXT_FIELDS = List.of("siteName^4", "town^3", "address^2", "description");
    private static final Pattern FRAME_ID = Pattern.compile("[0-9]{1,19}");
    private static final Pattern POSTCODE = Pattern.compile("(?:GIR0AA|[A-Z]{1,2}[0-9][A-Z0-9]?[0-9][A-Z]{2})");
    private static final String ID_FIELD = "frameIdKeyword";
    private static final String POSTCODE_FIELD = "postcodeNormalized";
    private static final String REFERENCE_FIELD = "externalReferences";

    private final SearchPort.Criteria criteria;
    private final Map<String, Query> filters = new LinkedHashMap<>();

    OpenSearchFrameQueries(SearchPort.Criteria criteria) {
        this.criteria = criteria;
        addFilter("environment", criteria.environments());
        addFilter("region", criteria.regions());
        addFilter("status", criteria.statuses());
        addFilter("type", criteria.types());
    }

    Identifier identifier() {
        String q = criteria.q();
        if (q == null) {
            return null;
        }
        if (FRAME_ID.matcher(q).matches()) {
            return new Identifier(ID_FIELD, q);
        }
        String postcode = FrameSearchDocument.normalizePostcode(q);
        return POSTCODE.matcher(postcode).matches() ? new Identifier(POSTCODE_FIELD, postcode) : null;
    }

    Query base(Identifier fallback) {
        return Query.of(query -> query.bool(bool -> {
            if (criteria.q() != null) {
                String text = criteria.q();
                bool.should(clause -> clause.multiMatch(match -> match.query(text).fields(TEXT_FIELDS)
                        .fuzziness("AUTO").maxExpansions(25)));
                bool.should(clause -> clause.multiMatch(phrase -> phrase.query(text).fields(TEXT_FIELDS)
                        .type(TextQueryType.Phrase).boost(4.0f)));
                bool.should(term(ID_FIELD, text), term(REFERENCE_FIELD, text),
                        term(POSTCODE_FIELD, FrameSearchDocument.normalizePostcode(text)));
                if (fallback != null) {
                    bool.should(clause -> clause.fuzzy(fuzzy -> fuzzy.field(fallback.field())
                            .value(FieldValue.of(fallback.value()))
                            .fuzziness("1").maxExpansions(25).transpositions(true).boost(0.5f)));
                }
                bool.minimumShouldMatch("1");
            }
            if (criteria.minSchoolDistance() != null || criteria.maxSchoolDistance() != null) {
                bool.filter(clause -> clause.range(range -> {
                    range.field("distanceToClosestSchool");
                    if (criteria.minSchoolDistance() != null) {
                        range.gte(JsonData.of(criteria.minSchoolDistance()));
                    }
                    if (criteria.maxSchoolDistance() != null) {
                        range.lte(JsonData.of(criteria.maxSchoolDistance()));
                    }
                    return range;
                }));
            }
            return bool;
        }));
    }

    Query filterExcept(String omitted) {
        var selected = filters.entrySet().stream().filter(entry -> !entry.getKey().equals(omitted))
                .map(Map.Entry::getValue).toList();
        return Query.of(query -> query.bool(bool -> bool.filter(selected)));
    }

    Map<String, Aggregation> facets() {
        Map<String, Aggregation> aggregations = new LinkedHashMap<>();
        for (String name : FACETS) {
            aggregations.put(name, Aggregation.of(aggregation -> aggregation.filter(filterExcept(name))
                    .aggregations("values", terms -> terms.terms(buckets -> buckets.field(name).size(REGION_BATCH)))));
        }
        return aggregations;
    }

    List<SortOptions> sort() {
        SortOptions byId = field("frameId", Asc);
        return switch (criteria.sort()) {
            case RELEVANCE -> List.of(SortOptions.of(sort -> sort.score(score -> score.order(Desc))), byId);
            case UPDATED_ASC -> List.of(field("updatedAtMicros", Asc), byId);
            case UPDATED_DESC -> List.of(field("updatedAtMicros", Desc), byId);
            case FRAME_ID_ASC -> List.of(byId);
            case FRAME_ID_DESC -> List.of(field("frameId", Desc));
        };
    }

    private void addFilter(String field, Set<?> values) {
        if (!values.isEmpty()) {
            var terms = values.stream().map(Object::toString).map(FieldValue::of).toList();
            filters.put(field, Query.of(query -> query.terms(filter -> filter.field(field)
                    .terms(options -> options.value(terms)))));
        }
    }

    private static Query term(String field, String value) {
        return Query.of(query -> query.term(term -> term.field(field).value(FieldValue.of(value)).boost(50.0f)));
    }

    private static SortOptions field(String name, SortOrder order) {
        return SortOptions.of(sort -> sort.field(field -> field.field(name).order(order)));
    }

    record Identifier(String field, String value) {
        Query exact(String original) {
            return Query.of(query -> query.bool(bool -> bool.should(term(field, value), term(REFERENCE_FIELD, original))
                    .minimumShouldMatch("1")));
        }
    }
}
