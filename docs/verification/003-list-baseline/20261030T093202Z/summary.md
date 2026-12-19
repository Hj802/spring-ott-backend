Scenario duration used for rates: 30s

| run | target/s | sent/s | success/s | error % | success p50 | p95 | p99 | max | error p95 | dropped | incomplete % | app CPU | MySQL CPU | k6 CPU |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| list_genre_r1000_1 | 1000 | 1000 | 1000 | 0.00 | 3.77 | 10.74 | 36.49 | 636.7 | - | 0 | 0.00 | 1.13 | 1.62 | 0.87 |
| list_genre_r1000_2 | 1000 | 1000 | 1000 | 0.00 | 4.00 | 24.85 | 82.30 | 309.3 | - | 0 | 0.00 | 1.35 | 1.83 | 0.94 |
| list_home_r1000_1 | 1000 | 1000 | 1000 | 0.00 | 2.53 | 4.95 | 21.26 | 602.5 | - | 0 | 0.00 | 1.02 | 0.62 | 0.83 |
| list_home_r1000_2 | 1000 | 1000 | 1000 | 0.00 | 2.60 | 4.36 | 20.45 | 423.1 | - | 0 | 0.00 | 1.01 | 0.62 | 0.84 |
| list_search_r1000_1 | 1000 | 1000 | 1000 | 0.00 | 3.20 | 6.17 | 21.02 | 65.6 | - | 0 | 0.00 | 1.08 | 1.16 | 0.88 |
| list_search_r1000_2 | 1000 | 1000 | 1000 | 0.00 | 3.09 | 5.83 | 21.66 | 460.7 | - | 0 | 0.00 | 1.04 | 1.10 | 0.83 |

Latency in ms. CPU = average cores used during the last scenario-length window before k6 ended (k6 setup logins excluded).
