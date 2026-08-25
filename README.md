# Graph-Bench-Marking

A Spring Boot service for benchmarking graph query performance on **CognoDB**
via the **Neo4j Java Driver**, using a Pokec-derived social graph dataset.

---

## 1. Project Architecture

```
Graph-Bench-Marking/
├── src/main/java/com/example/Test/
│   ├── benchmark/
│   │   └── BenchmarkRunner.java      # Core timing logic (System.nanoTime())
│   ├── controller/
│   │   └── BenchmarkController.java  # REST endpoint: GET /benchmark/run
│   ├── config/
│   │   └── Neo4jConfig.java          # Driver bean (bolt connection to CognoDB)
│   └── GraphBenchMarkingApplication.java
├── src/main/resources/
│   └── application.properties        # Connection + benchmark tuning
└── README.md
```

**Flow of a request:**

1. A client calls `GET /benchmark/run`.
2. `BenchmarkController` delegates to `BenchmarkRunner`.
3. `BenchmarkRunner` opens a fresh Neo4j `Session` per query execution
   (to reflect realistic per-request driver overhead), runs each query
   100 times against random user ids, and records wall-clock latency
   with `System.nanoTime()`.
4. Aggregate metrics (avg, p50, p95, min, max, error count) are computed
   per query type and returned as JSON.

### Required driver bean

`BenchmarkRunner` expects a Spring-managed `org.neo4j.driver.Driver` bean.
If your project doesn't already define one, add something like:

```java
@Configuration
public class Neo4jConfig {

    @Value("${cognodb.uri}")
    private String uri;

    @Value("${cognodb.username}")
    private String username;

    @Value("${cognodb.password}")
    private String password;

    @Bean(destroyMethod = "close")
    public Driver neo4jDriver() {
        return GraphDatabase.driver(uri, AuthTokens.basic(username, password));
    }
}
```

---

## 2. CognoDB Setup

CognoDB is accessed exclusively through the Bolt protocol via the
Neo4j Java Driver, so setup mirrors a standard Neo4j-compatible deployment.

### 2.1 Dependencies (`pom.xml`)

```xml
<dependency>
    <groupId>org.neo4j.driver</groupId>
    <artifactId>neo4j-java-driver</artifactId>
    <version>5.24.0</version>
</dependency>
```

### 2.2 Connection properties (`application.properties`)

```properties
cognodb.uri=bolt://localhost:7687
cognodb.username=neo4j
cognodb.password=changeme

# Benchmark tuning
benchmark.runs=100
benchmark.user.id.min=1
benchmark.user.id.max=128769
```

### 2.3 Constraints & Indexes

Before loading data, create a uniqueness constraint (which also creates a
backing index) on `User.id` — this is what makes single-hop lookups and
traversal starting points fast:

```cypher
CREATE CONSTRAINT user_id_unique IF NOT EXISTS
FOR (u:User) REQUIRE u.id IS UNIQUE;
```

For traversal-heavy workloads, ensure relationship direction is modeled
consistently (`FOLLOWS` outgoing edges only) to avoid bidirectional scans.

---

## 3. Pokec Dataset Stats

This benchmark suite uses a subset of the **Pokec social network dataset**
(Slovak social network, commonly used for graph-benchmarking research):

| Metric              | Value        |
|---------------------|--------------|
| Nodes (`User`)      | 128,769      |
| Relationships (`FOLLOWS`) | 300,000 |
| Avg out-degree      | ~2.33        |
| Node label          | `User`       |
| Relationship type   | `FOLLOWS`    |

User ids are assumed to be integers in the range `[1, 128769]`, which is
also the default range `BenchmarkRunner` samples from when selecting
random users for each of the 100 benchmark runs per query.

---

## 4. Batch Loading Optimization

To load the Pokec dataset efficiently into CognoDB, two optimizations are
used together:

### 4.1 Batch size of 5,000

Rows are loaded in batches of 5,000 using `UNWIND` + `CALL { ... } IN
TRANSACTIONS`, which keeps individual transactions small enough to avoid
excessive memory pressure and lock contention while still amortizing
transaction overhead across many rows:

```cypher
:auto
LOAD CSV WITH HEADERS FROM 'file:///pokec_users.csv' AS row
CALL {
  WITH row
  MERGE (u:User {id: toInteger(row.id)})
} IN TRANSACTIONS OF 5000 ROWS;
```

```cypher
:auto
LOAD CSV WITH HEADERS FROM 'file:///pokec_edges.csv' AS row
CALL {
  WITH row
  MATCH (a:User {id: toInteger(row.src)})
  MATCH (b:User {id: toInteger(row.dst)})
  MERGE (a)-[:FOLLOWS]->(b)
} IN TRANSACTIONS OF 5000 ROWS;
```

### 4.2 Index-first loading order

The uniqueness constraint/index on `User.id` (see §2.3) is created **before**
relationships are loaded. Loading edges without that index in place forces
a full node scan per `MATCH` during `MERGE`, which turns an O(1) lookup
into an O(n) scan repeated 300,000 times. Creating the index first keeps
edge loading close to linear in the number of edges.

**Recommended load order:**
1. Create constraints/indexes.
2. Batch-load nodes (5,000/batch).
3. Batch-load relationships (5,000/batch), relying on the now-indexed
   `User.id` for fast endpoint lookups.

---

## 5. API Endpoints

### `GET /benchmark/run`

Executes all four benchmark suites (100 runs each against random user ids)
and returns aggregate latency metrics.

**Example response:**

```json
{
  "timestamp": "2026-08-25T10:15:30.123Z",
  "totalElapsedMs": 842,
  "metrics": {
    "lookup": {
      "queryName": "Lookup",
      "totalRuns": 100,
      "errorCount": 0,
      "avgMs": 1.42,
      "p50Ms": 1.30,
      "p95Ms": 2.75,
      "minMs": 0.85,
      "maxMs": 4.10
    },
    "oneHopTraversal": {
      "queryName": "1-Hop Traversal",
      "totalRuns": 100,
      "errorCount": 0,
      "avgMs": 2.91,
      "p50Ms": 2.60,
      "p95Ms": 5.20,
      "minMs": 1.10,
      "maxMs": 8.30
    },
    "twoHopTraversal": {
      "queryName": "2-Hop Traversal",
      "totalRuns": 100,
      "errorCount": 0,
      "avgMs": 6.75,
      "p50Ms": 6.10,
      "p95Ms": 12.40,
      "minMs": 2.50,
      "maxMs": 18.90
    },
    "threeHopTraversal": {
      "queryName": "3-Hop Traversal",
      "totalRuns": 100,
      "errorCount": 0,
      "avgMs": 15.30,
      "p50Ms": 13.80,
      "p95Ms": 29.60,
      "minMs": 5.40,
      "maxMs": 41.20
    }
  }
}
```

On failure, the endpoint returns HTTP `500` with an `error`/`message` body.

---

## 6. Benchmarked Queries

| Query               | Cypher                                                                 |
|---------------------|-------------------------------------------------------------------------|
| Lookup              | `MATCH (u:User {id: $id}) RETURN u`                                     |
| 1-Hop Traversal     | `MATCH (u:User {id: $id})-[:FOLLOWS]->(f) RETURN f`                     |
| 2-Hop Traversal     | `MATCH (u:User {id: $id})-[:FOLLOWS*2]->(fof) RETURN COUNT(DISTINCT fof)` |
| 3-Hop Traversal     | `MATCH (u:User {id: $id})-[:FOLLOWS*3]->(f3) RETURN COUNT(DISTINCT f3)` |

---

## 7. Metric Explanations

- **avgMs (Average latency):** Mean execution time across all 100 runs of
  a given query, in milliseconds. Sensitive to outliers — a few slow runs
  can pull this up even if most runs are fast.
- **p50Ms (Median / 50th percentile):** The latency below which 50% of
  runs fell. A more robust "typical case" indicator than the average
  since it isn't skewed by tail outliers.
- **p95Ms (95th percentile):** The latency below which 95% of runs fell.
  This captures tail latency — the experience of your slowest 1-in-20
  requests — which matters for user-facing SLAs even when the average
  looks healthy.
- **minMs / maxMs:** Fastest and slowest single run observed; useful for
  spotting best-case caching effects and worst-case outliers (e.g. cold
  connections, GC pauses, lock contention).
- **totalRuns / errorCount:** Number of executions attempted and how many
  threw an exception (e.g. transient connection issues); errored runs are
  excluded from latency statistics but counted for visibility.

### Methodology notes

- Each run uses a **freshly opened Neo4j `Session`**, so measured latency
  includes realistic per-request session overhead rather than reusing a
  single warm session across all 100 runs.
- Timing spans from just before `session.run(...)` to just after the
  result is **fully materialized** via `Result#list()` — this avoids
  undercounting latency due to Neo4j's lazy/streamed result cursors.
- User ids are sampled uniformly at random from `[benchmark.user.id.min,
  benchmark.user.id.max]` (default `1..128769`) for each of the 100 runs,
  so results reflect average-case performance across the dataset rather
  than a single cached hot path.
- Percentiles use the nearest-rank method over the sorted latency sample.

---

## 8. Configuration Reference

| Property                    | Default   | Description                              |
|------------------------------|-----------|-------------------------------------------|
| `cognodb.uri`                | —         | Bolt URI for CognoDB                      |
| `cognodb.username`           | —         | CognoDB auth username                     |
| `cognodb.password`           | —         | CognoDB auth password                     |
| `benchmark.runs`             | `100`     | Number of runs per query type             |
| `benchmark.user.id.min`      | `1`       | Lower bound (inclusive) for random ids    |
| `benchmark.user.id.max`      | `128769`  | Upper bound (inclusive) for random ids    |
