#!/usr/bin/env python3
"""Deterministic measurement dataset for the work list baseline.

Prints SQL for a database migrated by Flyway (empty tables). The composition is fixed so every
run measures the same data; only the BCrypt salt of the shared account hash differs per run.

Usage: generate_catalog.py <bcrypt-hash-of-load-password> > seed.sql
"""
import random
import sys
from datetime import date, timedelta

SEED = 20261030
GENRES = 20
WORKS = 5000  # 4,500 PUBLISHED, 250 DRAFT, 250 ARCHIVED
USERS = 200
WORDS = ["달", "바다", "별", "숲", "도시", "겨울", "여름", "기억", "약속", "그림자"]
FIRST_DAY = date(2000, 1, 1)
DAYS = (date(2026, 12, 31) - FIRST_DAY).days
BATCH = 500


def status(i):
    return "DRAFT" if i % 20 == 0 else "ARCHIVED" if i % 20 == 1 else "PUBLISHED"


def rows(table, columns, values):
    for start in range(0, len(values), BATCH):
        chunk = ",\n".join(values[start:start + BATCH])
        print(f"INSERT INTO {table} ({', '.join(columns)}) VALUES\n{chunk};")


def main():
    if len(sys.argv) != 2 or not sys.argv[1].startswith("$2"):
        sys.exit("usage: generate_catalog.py <bcrypt-hash>")
    password_hash = sys.argv[1]
    rng = random.Random(SEED)

    print("SET NAMES utf8mb4;\nSET time_zone = '+00:00';\nSTART TRANSACTION;")
    rows("genres", ["id", "name"], [f"({g}, '장르 {g:02d}')" for g in range(1, GENRES + 1)])

    works, links = [], []
    for i in range(1, WORKS + 1):
        kind = "SERIES" if i % 3 == 0 else "MOVIE"
        released = FIRST_DAY + timedelta(days=rng.randrange(DAYS + 1))
        title = f"{WORDS[i % len(WORDS)]} {i:05d}"
        poster = f"'posters/{i:05d}.jpg'" if i % 4 else "NULL"
        works.append(
            f"({i}, '{kind}', '{title}', '{title} 소개', {poster}, '{released}', '{status(i)}')")
        for genre in sorted(rng.sample(range(1, GENRES + 1), 1 + i % 3)):
            links.append(f"({i}, {genre})")
    rows("works", ["id", "kind", "title", "synopsis", "poster_key", "release_date", "status"], works)
    rows("work_genres", ["work_id", "genre_id"], links)

    users = [f"('load_user_{u:03d}', '{password_hash}')" for u in range(USERS)]
    rows("users", ["username", "password_hash"], users)
    print("COMMIT;\nANALYZE TABLE works, work_genres, genres, users;")


if __name__ == "__main__":
    main()
