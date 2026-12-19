# Sourced by both benchmark scripts. Docker assigns names and fresh anonymous volumes.
# Save the ID before starting: even a port conflict must only clean up our own container.
DB_CONTAINER=
REDIS_CONTAINER=
DB_PASSWORD=bench_only_password
MYSQL_IMAGE=$(grep '^MYSQL_IMAGE=' .env.versions | cut -d= -f2-)

remove_containers() {
  local failed=0
  if [[ -n "$REDIS_CONTAINER" ]]; then
    if docker rm -fv "$REDIS_CONTAINER" >/dev/null; then REDIS_CONTAINER=; else failed=1; fi
  fi
  if [[ -n "$DB_CONTAINER" ]]; then
    if docker rm -fv "$DB_CONTAINER" >/dev/null; then DB_CONTAINER=; else failed=1; fi
  fi
  return "$failed"
}

sql() {
  docker exec -i -e MYSQL_PWD="$DB_PASSWORD" "$DB_CONTAINER" \
    mysql --default-character-set=utf8mb4 -h 127.0.0.1 -u ott_bench -D ott_bench "$@"
}

start_database() {
  local id
  id=$(docker create "$@" --memory 1g -v /var/lib/mysql \
    -e MYSQL_DATABASE=ott_bench -e MYSQL_USER=ott_bench -e MYSQL_PASSWORD="$DB_PASSWORD" \
    -e MYSQL_ROOT_PASSWORD="$DB_PASSWORD" -e TZ=UTC \
    "$MYSQL_IMAGE" --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci \
    --default-time-zone=+00:00)
  DB_CONTAINER=$id
  docker start "$DB_CONTAINER" >/dev/null
  for _ in $(seq 1 90); do
    if sql -e 'SELECT 1' </dev/null >/dev/null 2>&1; then return; fi
    sleep 1
  done
  echo "MySQL did not start" >&2
  return 1
}

start_redis() {
  local id
  id=$(docker create -p "127.0.0.1:$REDIS_PORT:6379" --memory 256m \
    -v /data "$REDIS_IMAGE" redis-server --appendonly yes)
  REDIS_CONTAINER=$id
  docker start "$REDIS_CONTAINER" >/dev/null
  for _ in $(seq 1 30); do
    if [[ $(docker exec "$REDIS_CONTAINER" redis-cli ping 2>/dev/null) == PONG ]]; then return; fi
    sleep 1
  done
  echo "Redis did not start" >&2
  return 1
}
