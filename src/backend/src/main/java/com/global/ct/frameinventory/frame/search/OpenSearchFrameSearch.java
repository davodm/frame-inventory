package com.global.ct.frameinventory.frame.search;

import com.global.ct.frameinventory.frame.DisplayType;
import com.global.ct.frameinventory.frame.FrameEnvironment;
import com.global.ct.frameinventory.frame.FrameStatus;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.opensearch.client.opensearch.OpenSearchAsyncClient;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.aggregations.Aggregate;
import org.opensearch.client.opensearch._types.aggregations.CompositeAggregationSource;
import org.opensearch.client.opensearch._types.aggregations.StringTermsAggregate;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.search.Hit;
import org.opensearch.client.opensearch.core.search.Pit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
class OpenSearchFrameSearch implements SearchPort {

    private static final Duration TIMEOUT = Duration.ofSeconds(2);
    private static final Logger LOG = LoggerFactory.getLogger(OpenSearchFrameSearch.class);

    private final OpenSearchAsyncClient client;
    private final FrameSearchCursor cursors;

    OpenSearchFrameSearch(OpenSearchAsyncClient client, FrameSearchCursor cursors) {
        this.client = client;
        this.cursors = cursors;
    }

    @Override
    public Page search(SearchPort.Criteria criteria) {
        var deadline = new Deadline();
        String scope = cursors.scope(criteria);
        long now = System.currentTimeMillis();
        var position = criteria.cursor() == null ? null : cursors.decode(criteria.cursor(), scope, now);
        long expiresAt = position == null ? now + FrameSearchCursor.LIFETIME.toMillis() : position.expiresAt();
        String pit = null;
        boolean keepPit = position != null;
        try {
            pit = position == null ? openPit(deadline) : position.pit();
            var queries = new OpenSearchFrameQueries(criteria);
            var identifier = queries.identifier();
            var base = queries.base(identifier != null && !exists(identifier.exact(criteria.q()), pit, deadline)
                    ? identifier : null);
            var result = findPage(criteria, position, pit, deadline, queries, base);
            var facets = facets(criteria, queries, base, pit, deadline, result.aggregations());
            List<Hit<FrameSearchDocument>> hits = result.hits().hits();
            List<Summary> items = hits.stream().limit(criteria.limit()).map(hit -> hit.source().summary()).toList();
            String next = null;
            if (hits.size() > criteria.limit()) {
                next = cursors.encode(scope, pit, expiresAt, hits.get(criteria.limit() - 1).sortVals());
            }
            deadline.remainingNanos();
            keepPit = keepPit || next != null;
            return new Page(items, result.hits().total().value(), criteria.limit(), next, facets);
        } catch (OpenSearchException exception) {
            if (position != null && exception.status() == 404) {
                throw FrameSearchCursor.invalid();
            }
            throw new SearchUnavailableException(exception);
        } catch (IOException exception) {
            throw new SearchUnavailableException(exception);
        } finally {
            if (!keepPit && pit != null) {
                release(pit);
            }
        }
    }

    private String openPit(Deadline deadline) throws IOException {
        var opened = deadline.await(client.createPit(request -> request.targetIndexes(OpenSearchFrameIndex.ALIAS)
                .allowPartialPitCreation(false).keepAlive(time -> time.time(FrameSearchCursor.LIFETIME.toSeconds() + "s"))));
        if (opened.shards().failed().intValue() != 0 || opened.shards().successful().intValue() == 0) {
            release(opened.pitId());
            throw new SearchUnavailableException();
        }
        return opened.pitId();
    }

    private boolean exists(Query query, String pit, Deadline deadline) throws IOException {
        var request = request(pit, deadline).query(query).size(1).source(source -> source.fetch(false));
        return !execute(request, Void.class, deadline).hits().hits().isEmpty();
    }

    private SearchResponse<FrameSearchDocument> findPage(SearchPort.Criteria criteria, FrameSearchCursor.Position position,
                                                       String pit, Deadline deadline, OpenSearchFrameQueries queries,
                                                       Query base) throws IOException {
        var sort = queries.sort();
        var request = request(pit, deadline).query(base).postFilter(queries.filterExcept(null))
                .size(criteria.limit() + 1).trackTotalHits(track -> track.enabled(true))
                .sort(sort).aggregations(queries.facets());
        if (position != null) {
            if (position.sort().size() != sort.size()) {
                throw FrameSearchCursor.invalid();
            }
            request.searchAfterVals(position.sort());
        }
        return execute(request, FrameSearchDocument.class, deadline);
    }

    private Facets facets(SearchPort.Criteria criteria, OpenSearchFrameQueries queries, Query base, String pit,
                          Deadline deadline, Map<String, Aggregate> buckets) throws IOException {
        var regions = terms(buckets, "region");
        Map<String, Long> regionCounts = regions.sumOtherDocCount() > 0 || regions.docCountErrorUpperBound() > 0
                ? allRegions(queries, base, pit, deadline) : counts(regions);
        criteria.regions().forEach(region -> regionCounts.putIfAbsent(region, 0L));
        return new Facets(enumCounts(terms(buckets, "environment"), FrameEnvironment.values()), regionCounts,
                enumCounts(terms(buckets, "status"), FrameStatus.values()),
                enumCounts(terms(buckets, "type"), DisplayType.values()));
    }

    private Map<String, Long> allRegions(OpenSearchFrameQueries queries, Query base, String pit, Deadline deadline)
            throws IOException {
        var source = CompositeAggregationSource.of(options -> options.terms(terms -> terms.field("region")));
        Map<String, Long> results = new TreeMap<>();
        String after = null;
        do {
            String cursor = after;
            var request = request(pit, deadline).size(0)
                    .query(query -> query.bool(bool -> bool.must(base).filter(queries.filterExcept("region"))))
                    .aggregations("regions", aggregation -> aggregation.composite(composite -> {
                        composite.size(OpenSearchFrameQueries.REGION_BATCH).sources(List.of(Map.of("region", source)));
                        return cursor == null ? composite : composite.after("region", cursor);
                    }));
            var result = execute(request, Void.class, deadline).aggregations().get("regions").composite();
            result.buckets().array().forEach(bucket -> results.put(bucket.key().get("region").to(String.class),
                    bucket.docCount()));
            after = result.afterKey().isEmpty() ? null : result.afterKey().get("region").to(String.class);
        } while (after != null);
        return results;
    }

    private static StringTermsAggregate terms(Map<String, Aggregate> buckets, String name) {
        return buckets.get(name).filter().aggregations().get("values").sterms();
    }

    private static Map<String, Long> counts(StringTermsAggregate terms) {
        Map<String, Long> result = new TreeMap<>();
        terms.buckets().array().forEach(bucket -> result.put(bucket.key(), bucket.docCount()));
        return result;
    }

    private static Map<String, Long> enumCounts(StringTermsAggregate terms, Enum<?>[] values) {
        Map<String, Long> counts = counts(terms);
        for (Enum<?> value : values) {
            counts.putIfAbsent(value.name(), 0L);
        }
        return counts;
    }

    private <T> SearchResponse<T> execute(SearchRequest.Builder request, Class<T> type, Deadline deadline)
            throws IOException {
        var response = deadline.await(client.search(request.build(), type));
        if (response.timedOut() || response.shards().failed().intValue() > 0) {
            throw new SearchUnavailableException();
        }
        return response;
    }

    private static SearchRequest.Builder request(String pit, Deadline deadline) {
        long millis = Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline.remainingNanos()));
        return new SearchRequest.Builder().pit(Pit.of(value -> value.id(pit))).allowPartialSearchResults(false)
                .cancelAfterTimeInterval(time -> time.time(millis + "ms"));
    }

    private void release(String pit) {
        try {
            client.deletePit(request -> request.pitId(List.of(pit))).exceptionally(failure -> {
                LOG.debug("Frame search snapshot will expire after {}", failure.getClass().getSimpleName());
                return null;
            });
        } catch (IOException | OpenSearchException exception) {
            LOG.debug("Frame search snapshot will expire after {}", exception.getClass().getSimpleName());
        }
    }

    private static final class Deadline {
        private final long expiresAt = System.nanoTime() + TIMEOUT.toNanos();

        long remainingNanos() {
            long remaining = expiresAt - System.nanoTime();
            if (remaining <= 0) {
                throw new SearchUnavailableException();
            }
            return remaining;
        }

        <T> T await(CompletableFuture<T> call) {
            try {
                return call.get(remainingNanos(), TimeUnit.NANOSECONDS);
            } catch (TimeoutException | SearchUnavailableException exception) {
                call.cancel(true);
                throw new SearchUnavailableException(exception);
            } catch (InterruptedException exception) {
                call.cancel(true);
                Thread.currentThread().interrupt();
                throw new SearchUnavailableException(exception);
            } catch (ExecutionException exception) {
                if (exception.getCause() instanceof OpenSearchException failure) {
                    throw failure;
                }
                throw new SearchUnavailableException(exception.getCause());
            }
        }
    }
}
