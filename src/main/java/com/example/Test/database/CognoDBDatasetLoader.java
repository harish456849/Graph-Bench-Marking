package com.example.Test.database;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.TransactionContext;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

@Component
public class CognoDBDatasetLoader {

    private static final String DATASET_FILE =
            "data/processed/pokec_300k.csv";

    private static final int MAX_RELATIONSHIPS = 300000;
    private static final int BATCH_SIZE = 1000;

    private final Driver driver;

    public CognoDBDatasetLoader(Driver driver) {
        this.driver = driver;
    }
    
    public void clearDatabase() {

        try (Session session = driver.session()) {

            session.executeWrite(transaction -> {

                transaction.run("""
                        MATCH (n)
                        DETACH DELETE n
                        """).consume();

                return null;
            });
        }

        System.out.println("CognoDB database cleared.");
    }
    public void verifyDataset() {

        try (Session session = driver.session()) {

            var result = session.run("""
                    MATCH (n:User)
                    RETURN count(n) AS nodes
                    """);

            var record = result.single();

            System.out.println(
                    "Nodes in CognoDB: "
                            + record.get("nodes").asLong()
            );

            var relationshipResult = session.run("""
                    MATCH ()-[r:FOLLOWS]->()
                    RETURN count(r) AS relationships
                    """);

            var relationshipRecord = relationshipResult.single();

            System.out.println(
                    "Relationships in CognoDB: "
                            + relationshipRecord
                            .get("relationships")
                            .asLong()
            );
        }
    }

    public void loadDataset() throws IOException {

        Path path = Paths.get(DATASET_FILE);

        long startTime = System.nanoTime();

        long relationshipCount = 0;

        List<RelationshipRecord> batch =
                new ArrayList<>(BATCH_SIZE);

        try (
                BufferedReader reader =
                        Files.newBufferedReader(
                                path,
                                StandardCharsets.UTF_8
                        )
        ) {

            // Skip CSV header
            reader.readLine();

            String line;

            while ((line = reader.readLine()) != null
                    && relationshipCount < MAX_RELATIONSHIPS) {

                String[] parts = line.split(",");

                if (parts.length != 2) {
                    continue;
                }

                long source = Long.parseLong(parts[0]);
                long target = Long.parseLong(parts[1]);

                batch.add(
                        new RelationshipRecord(source, target)
                );

                if (batch.size() == BATCH_SIZE) {

                    insertBatch(batch);

                    relationshipCount += batch.size();

                    batch.clear();
                }
            }

            // Insert remaining records
            if (!batch.isEmpty()) {

                insertBatch(batch);

                relationshipCount += batch.size();

                batch.clear();
            }
        }

        long endTime = System.nanoTime();

        double elapsedSeconds =
                (endTime - startTime) / 1_000_000_000.0;

        double relationshipsPerSecond =
                relationshipCount / elapsedSeconds;

        System.out.println(
                "=============================="
        );

        System.out.println(
                "CognoDB Dataset Loading Complete"
        );

        System.out.println(
                "Relationships loaded: "
                        + relationshipCount
        );

        System.out.println(
                "Total load time: "
                        + elapsedSeconds
                        + " seconds"
        );

        System.out.println(
                "Relationships/sec: "
                        + relationshipsPerSecond
        );

        System.out.println(
                "=============================="
        );
    }

    private void insertBatch(
            List<RelationshipRecord> batch
    ) {

        try (Session session = driver.session()) {

            session.executeWrite(
                    transaction -> {

                        String query = """
                                UNWIND $rows AS row

                                MERGE (source:User {
                                    id: row.source
                                })

                                MERGE (target:User {
                                    id: row.target
                                })

                                MERGE (
                                    source
                                )-[:FOLLOWS]->(
                                    target
                                )
                                """;

                        transaction.run(
                                query,
                                java.util.Map.of(
                                        "rows",
                                        batch.stream()
                                                .map(record ->
                                                        java.util.Map.of(
                                                                "source",
                                                                record.source(),
                                                                "target",
                                                                record.target()
                                                        )
                                                )
                                                .toList()
                                )
                        ).consume();
                        
                        return null;
                    }
            );
        }
    }

    private record RelationshipRecord(
            long source,
            long target
    ) {
    }
}
