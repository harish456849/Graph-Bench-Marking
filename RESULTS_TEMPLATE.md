# Results matrix

Fill this table only after each platform completes the same dataset and workload. `pending` is intentional; do not invent measurements.

| Platform | Tier and region | vCPU / RAM / storage | Nodes / relationships | Load seconds | Relationships/s | 1-hop p50 / p95 ms | 2-hop p50 / p95 ms | 3-hop p50 / p95 ms | Point p50 / p95 ms | Range p50 / p95 ms | Aggregation p50 / p95 ms | Mixed ops/s | Caveats |
|---|---|---|---|---:|---:|---|---|---|---|---|---|---:|---|
| CognoDB Cloud | pending | 0.5 vCPU / 256 MB / 1 GB | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending |
| Neo4j Aura | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending |
| Memgraph Cloud | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending |
| FalkorDB Cloud | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | Uses a different client protocol; document its equivalent query implementation. |
| Neo4j Community, self-hosted | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | pending | Same engine as Aura; deployment comparison only. |

## Methodology notes

- Dataset source: SNAP soc-Pokec sample, `data/processed/pokec_300k.csv`.
- Dataset target: 300,000 relationships; record the final node count returned by `/cognodb/verify`.
- Read workload: 10 warm-up iterations, 100 measured iterations, p50 and p95 reported.
- Mixed workload: 10 clients, 100 operations each, 80% reads and 20% isolated `BENCHMARK_WRITE` relationships.
- Run every platform from the same client computer and repeat failed/unstable runs. State all deviations here.
