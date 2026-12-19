Scenario duration used for rates: 30s

| run | target/s | sent/s | success/s | error % | success p50 | p95 | p99 | max | error p95 | dropped | incomplete % | app CPU | MySQL CPU | k6 CPU |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| list_genre_r2000_1 | 2000 | 1842 | 1842 | 0.00 | 1456.57 | 2322.34 | 2428.55 | 3062.5 | - | 4747 | 0.00 | 1.85 | 3.21 | 1.49 |
| list_genre_r2000_2 | 2000 | 1830 | 1830 | 0.00 | 1793.65 | 2611.58 | 2777.55 | 3187.6 | - | 5095 | 0.00 | 1.80 | 3.18 | 1.51 |
| list_home_r2000_1 | 2000 | 2000 | 2000 | 0.00 | 3.38 | 51.09 | 120.84 | 532.1 | - | 0 | 0.00 | 1.89 | 1.22 | 1.48 |
| list_home_r2000_2 | 2000 | 2000 | 2000 | 0.00 | 3.41 | 50.99 | 99.88 | 438.5 | - | 0 | 0.00 | 1.94 | 1.24 | 1.53 |
| list_search_r2000_1 | 2000 | 2000 | 2000 | 0.00 | 9.83 | 455.64 | 584.32 | 966.4 | - | 0 | 0.00 | 1.95 | 2.46 | 1.44 |
| list_search_r2000_2 | 2000 | 2000 | 2000 | 0.00 | 64.88 | 403.67 | 507.62 | 971.0 | - | 0 | 0.00 | 2.03 | 2.52 | 1.47 |

Latency in ms. CPU = average cores used during the last scenario-length window before k6 ended (k6 setup logins excluded).
