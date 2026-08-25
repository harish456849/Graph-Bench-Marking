package com.example.Test.benchmark;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Result;
import org.neo4j.driver.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Benchmarks core graph-traversal query patterns (single-node lookup, and
 * 1/2/3-hop traversals) against CognoDB using the Neo4j Java Driver.
 * <p>
 * Each query is executed {@code benchmark.runs} times (default 100) against
 * randomly selected user ids drawn from the Pokec-derived dataset id range
 * ({@code benchmark.user.id.min} .. {@code benchmark.user.id.max}), and
 * latency is measured with {@link System#nanoTime()} around the full
 * request/response cycle (including result materialization via
 * {@code Result#list()}), which is the fairest way to capture true
 * end-to-end query cost rather than just the time to get a cursor back.
 * <p>
 * A fresh {@link Session} is opened per run to reflect realistic
 * per-request driver overhead rather than an artificially warmed single
 * session.
 */
@Component
public class BenchmarkRunner {

    private static final Logger log = LoggerFactory.getLogger(BenchmarkRunner.class);
    private static final int DEFAULT_RUNS = 100;

    private final Driver driver;

    @Value("${benchmark.user.id.min:1}")
    private long minUserId;

    @Value("${benchmark.user.id.max:128769}")
    private long maxUserId;

    @Value("${benchmark.runs:100}")
    private int numberOfRuns;

    private static final String LOOKUP_QUERY =
            "MATCH (u:User {id: $id}) RETURN u";

    private static final String ONE_HOP_QUERY =
            "MATCH (u:User {id: $id})-[:FOLLOWS]->(f) RETURN f";

    private static final String TWO_HOP_QUERY =
            "MATCH (u:User {id: $id})-[:FOLLOWS*2]->(fof) RETURN COUNT(DISTINCT fof)";

    private static final String THREE_HOP_QUERY =
            "MATCH (u:User {id: $id})-[:FOLLOWS*3]->(f3) RETURN COUNT(DISTINCT f3)";

    public BenchmarkRunner(Driver driver) {
        this.driver = driver;
    }

    /**
     * Runs all benchmark suites and returns a map keyed by a short logical
     * name for each query, suitable for direct JSON serialization.
     */
    public Map<String, BenchmarkResult> runAll() {
        Map<String, BenchmarkResult> results = new LinkedHashMap<>();
        results.put("lookup", benchmarkQuery("Lookup", LOOKUP_QUERY));
        results.put("oneHopTraversal", benchmarkQuery("1-Hop Traversal", ONE_HOP_QUERY));
        results.put("twoHopTraversal", benchmarkQuery("2-Hop Traversal", TWO_HOP_QUERY));
        results.put("threeHopTraversal", benchmarkQuery("3-Hop Traversal", THREE_HOP_QUERY));
        return results;
    }

    private BenchmarkResult benchmarkQuery(String displayName, String cypher) {
        int runs = numberOfRuns > 0 ? numberOfRuns : DEFAULT_RUNS;
        List<Long> latenciesNs = new ArrayList<>(runs);
        int errorCount = 0;

        for (int i = 0; i < runs; i++) {
            long userId = randomUserId();
            try (Session session = driver.session()) {
                long start = System.nanoTime();
                Result result = session.run(cypher, Collections.singletonMap("id", userId));
                result.list(); // force full consumption so we measure real end-to-end latency
                long elapsedNs = System.nanoTime() - start;
                latenciesNs.add(elapsedNs);
            } catch (Exception e) {
                errorCount++;
                log.warn("Query [{}] failed for userId={}: {}", displayName, userId, e.getMessage());
            }
        }

        return buildResult(displayName, runs, errorCount, latenciesNs);
    }

    private long randomUserId() {
        return ThreadLocalRandom.current().nextLong(minUserId, maxUserId + 1);
    }

    private BenchmarkResult buildResult(String displayName, int totalRuns, int errorCount, List<Long> latenciesNs) {
        if (latenciesNs.isEmpty()) {
            return new BenchmarkResult(displayName, totalRuns, errorCount, 0, 0, 0, 0, 0);
        }

        List<Long> sorted = new ArrayList<>(latenciesNs);
        Collections.sort(sorted);

        double avgMs = sorted.stream().mapToLong(Long::longValue).average().orElse(0) / 1_000_000.0;
        double minMs = sorted.get(0) / 1_000_000.0;
        double maxMs = sorted.get(sorted.size() - 1) / 1_000_000.0;
        double p50Ms = percentileNs(sorted, 50) / 1_000_000.0;
        double p95Ms = percentileNs(sorted, 95) / 1_000_000.0;

        return new BenchmarkResult(
                displayName,
                totalRuns,
                errorCount,
                round(avgMs),
                round(p50Ms),
                round(p95Ms),
                round(minMs),
                round(maxMs)
        );
    }

    /**
     * Nearest-rank percentile over a pre-sorted (ascending) list of
     * nanosecond latencies.
     */
    private long percentileNs(List<Long> sortedValues, double percentile) {
        if (sortedValues.isEmpty()) {
            return 0L;
        }
        int index = (int) Math.ceil((percentile / 100.0) * sortedValues.size()) - 1;
        index = Math.max(0, Math.min(index, sortedValues.size() - 1));
        return sortedValues.get(index);
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    /**
     * Immutable aggregate latency metrics (in milliseconds) for a single
     * benchmarked query.
     */
    public static class BenchmarkResult {
        private final String queryName;
        private final int totalRuns;
        private final int errorCount;
        private final double avgMs;
        private final double p50Ms;
        private final double p95Ms;
        private final double minMs;
        private final double maxMs;

        public BenchmarkResult(String queryName, int totalRuns, int errorCount,
                                double avgMs, double p50Ms, double p95Ms,
                                double minMs, double maxMs) {
            this.queryName = queryName;
            this.totalRuns = totalRuns;
            this.errorCount = errorCount;
            this.avgMs = avgMs;
            this.p50Ms = p50Ms;
            this.p95Ms = p95Ms;
            this.minMs = minMs;
            this.maxMs = maxMs;
        }

        public String getQueryName() {
            return queryName;
        }

        public int getTotalRuns() {
            return totalRuns;
        }

        public int getErrorCount() {
            return errorCount;
        }

        public double getAvgMs() {
            return avgMs;
        }

        public double getP50Ms() {
            return p50Ms;
        }

        public double getP95Ms() {
            return p95Ms;
        }

        public double getMinMs() {
            return minMs;
        }

        public double getMaxMs() {
            return maxMs;
        }
    }
}
