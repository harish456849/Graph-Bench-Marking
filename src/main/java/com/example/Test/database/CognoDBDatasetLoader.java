package com.example.Test.database;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class CognoDBDatasetLoader {

    private static final String DATASET_FILE =
            "data/processed/pokec_300k.csv";

    private static final int MAX_RELATIONSHIPS = 300_000;

    /*
     * Larger batches reduce the number of network round trips.
     */
    private static final int BATCH_SIZE = 5_000;

    private final Driver driver;

    public CognoDBDatasetLoader(Driver driver) {
        this.driver = driver;
    }

    // ---------------------------------------------------------
    // CLEAR DATABASE
    // ---------------------------------------------------------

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

    // ---------------------------------------------------------
    // CREATE CONSTRAINT
    // ---------------------------------------------------------

    private void createUserConstraint() {

        try (Session session = driver.session()) {

            session.run("""
                    CREATE CONSTRAINT user_id_unique IF NOT EXISTS
                    FOR (u:User)
                    REQUIRE u.id IS UNIQUE
                    """).consume();
        }

        System.out.println("User ID uniqueness constraint verified.");
    }

    // ---------------------------------------------------------
    // VERIFY DATASET
    // ---------------------------------------------------------

    public void verifyDataset() {

        try (Session session = driver.session()) {

            var nodeResult = session.run("""
                    MATCH (n:User)
                    RETURN count(n) AS nodes
                    """);

            var nodeRecord = nodeResult.single();

            long nodes =
                    nodeRecord.get("nodes").asLong();

            System.out.println(
                    "Nodes in CognoDB: " + nodes
            );

            var relationshipResult = session.run("""
                    MATCH ()-[r:FOLLOWS]->()
                    RETURN count(r) AS relationships
                    """);

            var relationshipRecord =
                    relationshipResult.single();

            long relationships =
                    relationshipRecord
                            .get("relationships")
                            .asLong();

            System.out.println(
                    "Relationships in CognoDB: "
                            + relationships
            );
        }
    }

    // ---------------------------------------------------------
    // LOAD DATASET
    // ---------------------------------------------------------

    public void loadDataset() throws IOException {

        Path path = Paths.get(DATASET_FILE);

        if (!Files.exists(path)) {
            throw new IOException(
                    "Dataset file not found: "
                            + path.toAbsolutePath()
            );
        }

        /*
         * Create the uniqueness constraint before loading.
         * This makes MERGE on User.id much safer and faster.
         */
        createUserConstraint();

        long startTime = System.nanoTime();

        long relationshipCount = 0;

        List<RelationshipRecord> batch =
                new ArrayList<>(BATCH_SIZE);

        /*
         * IMPORTANT:
         * One Session is reused for the complete load.
         */
        try (
                BufferedReader reader =
                        Files.newBufferedReader(
                                path,
                                StandardCharsets.UTF_8
                        );

                Session session = driver.session()
        ) {

            // Skip CSV header
            String header = reader.readLine();

            if (header == null) {
                throw new IOException(
                        "Dataset file is empty."
                );
            }

            String line;

            while (
                    (line = reader.readLine()) != null
                            && relationshipCount < MAX_RELATIONSHIPS
            ) {

                line = line.trim();

                if (line.isEmpty()) {
                    continue;
                }

                String[] parts = line.split(",");

                if (parts.length != 2) {
                    continue;
                }

                long source =
                        Long.parseLong(parts[0].trim());

                long target =
                        Long.parseLong(parts[1].trim());

                batch.add(
                        new RelationshipRecord(
                                source,
                                target
                        )
                );

                if (batch.size() >= BATCH_SIZE) {

                    insertBatch(session, batch);

                    relationshipCount += batch.size();

                    batch.clear();

                    printProgress(
                            relationshipCount
                    );
                }
            }

            /*
             * Insert remaining relationships.
             */
            if (!batch.isEmpty()) {

                insertBatch(session, batch);

                relationshipCount += batch.size();

                batch.clear();

                printProgress(
                        relationshipCount
                );
            }
        }

        long endTime = System.nanoTime();

        double elapsedSeconds =
                (endTime - startTime)
                        / 1_000_000_000.0;

        double relationshipsPerSecond =
                elapsedSeconds > 0
                        ? relationshipCount
                        / elapsedSeconds
                        : 0;

        System.out.println();
        System.out.println(
                "======================================"
        );
        System.out.println(
                "CognoDB Dataset Loading Complete"
        );
        System.out.println(
                "======================================"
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
                "======================================"
        );
    }

    // ---------------------------------------------------------
    // INSERT ONE BATCH
    // ---------------------------------------------------------

    private void insertBatch(
            Session session,
            List<RelationshipRecord> batch
    ) {

        List<Map<String, Long>> rows =
                batch.stream()
                        .map(record ->
                                Map.of(
                                        "source",
                                        record.source(),

                                        "target",
                                        record.target()
                                )
                        )
                        .toList();

        session.executeWrite(transaction -> {

            transaction.run(
                    """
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
                    """,
                    Map.of("rows", rows)
            ).consume();

            return null;
        });
    }

    // ---------------------------------------------------------
    // PROGRESS
    // ---------------------------------------------------------

    private void printProgress(
            long relationshipCount
    ) {

        double percentage =
                (relationshipCount * 100.0)
                        / MAX_RELATIONSHIPS;

        System.out.printf(
                "Loaded %,d / %,d relationships (%.2f%%)%n",
                relationshipCount,
                MAX_RELATIONSHIPS,
                percentage
        );
    }

    // ---------------------------------------------------------
    // RECORD
    // ---------------------------------------------------------

    private record RelationshipRecord(
            long source,
            long target
    ) {
    }
}