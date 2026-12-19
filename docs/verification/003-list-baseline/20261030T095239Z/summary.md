Scenario duration used for rates: 30s

| run | target/s | sent/s | success/s | error % | success p50 | p95 | p99 | max | error p95 | dropped | incomplete % | app CPU | MySQL CPU | k6 CPU |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| list_genre_r2000_1 | 2000 | 2000 | 2000 | 0.00 | 8.23 | 370.18 | 544.93 | 954.0 | - | 0 | 0.00 | 2.20 | 3.65 | 1.49 |
| list_genre_r2000_2 | 2000 | 1857 | 1857 | 0.00 | 620.90 | 1892.61 | 2198.34 | 3415.6 | - | 4281 | 0.00 | 2.45 | 4.12 | 1.62 |
| list_home_r2000_1 | 2000 | 2000 | 2000 | 0.00 | 3.33 | 18.92 | 48.28 | 493.8 | - | 0 | 0.00 | 1.92 | 1.24 | 1.49 |
| list_home_r2000_2 | 2000 | 2000 | 2000 | 0.00 | 3.45 | 21.83 | 58.91 | 173.7 | - | 0 | 0.00 | 2.13 | 1.30 | 1.57 |
| list_search_r2000_1 | 2000 | 2000 | 2000 | 0.00 | 4.84 | 34.56 | 83.05 | 254.6 | - | 0 | 0.00 | 2.00 | 2.54 | 1.46 |
| list_search_r2000_2 | 2000 | 2000 | 2000 | 0.00 | 4.85 | 51.66 | 139.60 | 506.6 | - | 0 | 0.00 | 2.13 | 2.56 | 1.48 |

Latency in ms. CPU = average cores used during the last scenario-length window before k6 ended (k6 setup logins excluded).
