Scenario duration used for rates: 150s

| run | target/s | sent/s | success/s | error % | success p50 | p95 | p99 | max | error p95 | dropped | incomplete % | app CPU | MySQL CPU | k6 CPU | Redis hit % |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| list_genre_r2000_redis_1 | 2000 | 2000 | 2000 | 0.00 | 0.76 | 1.04 | 9.67 | 948.6 | - | 0 | 0.00 | 0.97 | 0.01 | 1.19 | 99.98 |
| list_home_r2000_redis_1 | 2000 | 2000 | 2000 | 0.00 | 0.73 | 0.96 | 8.68 | 1033.2 | - | 0 | 0.00 | 0.92 | 0.00 | 1.12 | 99.97 |

Latency in ms. Redis hit % = keyspace hits / (hits + misses) during the measured run. CPU = average cores used during the last scenario-length window before k6 ended (k6 setup logins excluded).
