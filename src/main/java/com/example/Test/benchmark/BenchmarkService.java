package com.example.Test.benchmark;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.Values;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Runs the same small Cypher workload against whichever Bolt-compatible database
 * is configured through COGNODB_* environment variables. Rename those variables
 * per run only in your local shell; never put credentials in source control.
 */
@Service
public class BenchmarkService {

    private static final Path DATASET = Path.of("data/processed/pokec_300k.csv");
    private static final int WARMUP_ITERATIONS = 10;
    private final Driver driver;

    public BenchmarkService(Driver driver) {
        this.driver = driver;
    }

    public Map<String, Object> run(int iterations, int concurrency) throws Exception {
        if (iterations < 1 || concurrency < 1) {
            throw new IllegalArgumentException("iterations and concurrency must be positive");
        }

        List<Long> startNodes = readStartNodes();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("warmupIterations", WARMUP_ITERATIONS);
        result.put("measurementIterations", iterations);
        result.put("concurrency", concurrency);
        result.put("traversal1Hop", measure("MATCH (u:User {id: $id})-[:FOLLOWS]->() RETURN count(*)", startNodes, iterations, false));
        result.put("traversal2Hop", measure("MATCH (u:User {id: $id})-[:FOLLOWS]->()-[:FOLLOWS]->() RETURN count(*)", startNodes, iterations, false));
        result.put("traversal3Hop", measure("MATCH (u:User {id: $id})-[:FOLLOWS]->()-[:FOLLOWS]->()-[:FOLLOWS]->() RETURN count(*)", startNodes, iterations, false));
        result.put("pointLookup", measure("MATCH (u:User {id: $id}) RETURN u.id", startNodes, iterations, false));
        result.put("indexedRangeLookup", measure("MATCH (u:User) WHERE u.id >= $id AND u.id < $upper RETURN count(u)", startNodes, iterations, true));
        result.put("aggregation", measure("MATCH (:User)-[r:FOLLOWS]->() RETURN count(r)", startNodes, iterations, false));
        result.put("mixedWorkload", mixedWorkload(startNodes, concurrency));
        return result;
    }

    private Map<String, Double> measure(String query, List<Long> startNodes, int iterations, boolean range) {
        Random random = new Random(42);
        try (Session session = driver.session()) {
            for (int i = 0; i < WARMUP_ITERATIONS; i++) runQuery(session, query, startNodes.get(random.nextInt(startNodes.size())), range);
            List<Double> milliseconds = new ArrayList<>();
            for (int i = 0; i < iterations; i++) {
                long started = System.nanoTime();
                runQuery(session, query, startNodes.get(random.nextInt(startNodes.size())), range);
                milliseconds.add((System.nanoTime() - started) / 1_000_000.0);
            }
            Collections.sort(milliseconds);
            return Map.of("p50Ms", percentile(milliseconds, .50), "p95Ms", percentile(milliseconds, .95));
        }
    }

    private void runQuery(Session session, String query, long id, boolean range) {
        if (range) session.run(query, Values.parameters("id", id, "upper", id + 10)).consume();
        else session.run(query, Values.parameters("id", id)).consume();
    }

    private Map<String, Object> mixedWorkload(List<Long> startNodes, int concurrency) throws Exception {
        // 80 reads / 20 writes. BENCHMARK_WRITE relationships never alter source FOLLOWS data.
        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        long started = System.nanoTime();
        List<Future<Integer>> futures = new ArrayList<>();
        for (int client = 0; client < concurrency; client++) {
            final int clientId = client;
            futures.add(pool.submit(() -> {
                Random random = new Random(100 + clientId);
                int completed = 0;
                try (Session session = driver.session()) {
                    for (int operation = 0; operation < 100; operation++) {
                        long id = startNodes.get(random.nextInt(startNodes.size()));
                        if (operation % 5 == 0) {
                            session.run("MATCH (u:User {id: $id}) MERGE (u)-[:BENCHMARK_WRITE {client: $client, operation: $operation}]->(u)", Values.parameters("id", id, "client", clientId, "operation", operation)).consume();
                        } else {
                            session.run("MATCH (u:User {id: $id})-[:FOLLOWS]->() RETURN count(*)", Values.parameters("id", id)).consume();
                        }
                        completed++;
                    }
                }
                return completed;
            }));
        }
        int completed = 0;
        for (Future<Integer> future : futures) completed += future.get();
        pool.shutdown();
        double seconds = (System.nanoTime() - started) / 1_000_000_000.0;
        return Map.of("operations", completed, "seconds", seconds, "operationsPerSecond", completed / seconds);
    }

    private List<Long> readStartNodes() throws IOException {
        List<Long> nodes = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(DATASET, StandardCharsets.UTF_8)) {
            reader.readLine(); // CSV header
            String line;
            while ((line = reader.readLine()) != null && nodes.size() < 10_000) {
                String[] values = line.split(",");
                if (values.length == 2) nodes.add(Long.parseLong(values[0]));
            }
        }
        if (nodes.isEmpty()) throw new IllegalStateException("No start nodes found in " + DATASET);
        return nodes;
    }

    private double percentile(List<Double> values, double percentile) {
        return values.get((int) Math.ceil(percentile * values.size()) - 1);
    }
}
