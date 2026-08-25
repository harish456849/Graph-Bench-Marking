package com.example.Test.dataset;

import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.zip.GZIPInputStream;
import java.util.HashSet;
import java.util.Set;

@Component
public class PokecDatasetPreparator {

    private static final String INPUT_FILE =
            "data/raw/soc-pokec-relationships.txt.gz";

    private static final String OUTPUT_FILE =
            "data/processed/pokec_300k.csv";

    private static final int TARGET_RELATIONSHIPS = 300_000;
    
    

    Set<String> nodes = new HashSet<>();
    Set<String> relationships = new HashSet<>();
    public void prepareDataset() throws IOException {

        Path inputPath = Paths.get(INPUT_FILE);
        Path outputPath = Paths.get(OUTPUT_FILE);

        Files.createDirectories(outputPath.getParent());

        long relationshipCount = 0;
        long nodeCount = 0;

        try (
                InputStream fileInput =
                        Files.newInputStream(inputPath);

                GZIPInputStream gzipInput =
                        new GZIPInputStream(fileInput);

                BufferedReader reader =
                        new BufferedReader(
                                new InputStreamReader(
                                        gzipInput,
                                        StandardCharsets.UTF_8
                                )
                        );

                BufferedWriter writer =
                        Files.newBufferedWriter(
                                outputPath,
                                StandardCharsets.UTF_8
                        )
        ) {

            writer.write("source,target");
            writer.newLine();

            String line;

            while ((line = reader.readLine()) != null
                    && relationshipCount < TARGET_RELATIONSHIPS) {

                line = line.trim();

                // Ignore empty lines
                if (line.isEmpty()) {
                    continue;
                }

                // Ignore comments
                if (line.startsWith("#")) {
                    continue;
                }

                String[] parts = line.split("\\s+");

                if (parts.length < 2) {
                    continue;
                }

                String source = parts[0];
                String target = parts[1];
                
                nodes.add(source);
                nodes.add(target);

                String relationship = source + "->" + target;
                relationships.add(relationship);

                writer.write(source);
                writer.write(",");
                writer.write(target);
                writer.newLine();

                relationshipCount++;
            }
        }

        System.out.println("Dataset preparation completed.");
        System.out.println("Relationships read: " + relationshipCount);
        System.out.println("Unique relationships: " + relationships.size());
        System.out.println("Unique nodes: " + nodes.size());
        System.out.println(
                "Output file: " + outputPath.toAbsolutePath()
        );
    }
}
