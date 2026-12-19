-- Initial core schema copied from reviewed design/schema.sql (2026-10-29).
-- Run in an empty database selected by the operator; no DROP/CREATE DATABASE.
-- Application connections must use UTC and strict SQL mode.
-- See DB_DESIGN.md for service-enforced rules and validation checklist.
SET NAMES utf8mb4;
SET time_zone = '+00:00';

CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(50) CHARACTER SET ascii COLLATE ascii_general_ci NOT NULL,
    password_hash VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    role VARCHAR(10) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'USER',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_users_username (username),
    CONSTRAINT ck_users_role CHECK (role IN ('USER', 'ADMIN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE works (
    id BIGINT NOT NULL AUTO_INCREMENT,
    kind VARCHAR(10) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title VARCHAR(200) NOT NULL,
    synopsis TEXT NOT NULL,
    poster_key VARCHAR(512) NULL,
    release_date DATE NOT NULL,
    status VARCHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'DRAFT',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_works_catalog (status, release_date DESC, id DESC),
    CONSTRAINT ck_works_kind CHECK (kind IN ('MOVIE', 'SERIES')),
    CONSTRAINT ck_works_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    CONSTRAINT ck_works_title CHECK (CHAR_LENGTH(TRIM(title)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE seasons (
    id BIGINT NOT NULL AUTO_INCREMENT,
    work_id BIGINT NOT NULL,
    season_number SMALLINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    synopsis TEXT NULL,
    release_date DATE NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_seasons_number (work_id, season_number),
    -- Explicit unique referenced key for the composite video foreign key.
    UNIQUE KEY uq_seasons_id_work (id, work_id),
    CONSTRAINT fk_seasons_work FOREIGN KEY (work_id) REFERENCES works (id),
    CONSTRAINT ck_seasons_number CHECK (season_number > 0),
    CONSTRAINT ck_seasons_title CHECK (CHAR_LENGTH(TRIM(title)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE videos (
    id BIGINT NOT NULL AUTO_INCREMENT,
    work_id BIGINT NOT NULL,
    season_id BIGINT NULL,
    episode_number SMALLINT NULL,
    title VARCHAR(200) NOT NULL,
    duration_seconds INT NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    status VARCHAR(12) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'DRAFT',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_videos_episode (season_id, episode_number),
    KEY ix_videos_work (work_id),
    KEY ix_videos_season_work (season_id, work_id),
    CONSTRAINT fk_videos_work FOREIGN KEY (work_id) REFERENCES works (id),
    CONSTRAINT fk_videos_season_work FOREIGN KEY (season_id, work_id)
        REFERENCES seasons (id, work_id),
    CONSTRAINT ck_videos_episode_shape CHECK (
        (season_id IS NULL AND episode_number IS NULL)
        OR (season_id IS NOT NULL AND episode_number IS NOT NULL AND episode_number > 0)
    ),
    CONSTRAINT ck_videos_duration CHECK (duration_seconds > 0),
    CONSTRAINT ck_videos_title CHECK (CHAR_LENGTH(TRIM(title)) > 0),
    CONSTRAINT ck_videos_storage CHECK (CHAR_LENGTH(TRIM(storage_key)) > 0),
    CONSTRAINT ck_videos_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE genres (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(50) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_genres_name (name),
    CONSTRAINT ck_genres_name CHECK (CHAR_LENGTH(TRIM(name)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE work_genres (
    work_id BIGINT NOT NULL,
    genre_id BIGINT NOT NULL,
    PRIMARY KEY (work_id, genre_id),
    KEY ix_work_genres_genre (genre_id, work_id),
    CONSTRAINT fk_work_genres_work FOREIGN KEY (work_id) REFERENCES works (id),
    CONSTRAINT fk_work_genres_genre FOREIGN KEY (genre_id) REFERENCES genres (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE watch_progress (
    user_id BIGINT NOT NULL,
    video_id BIGINT NOT NULL,
    position_seconds INT NOT NULL,
    last_watched_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, video_id),
    KEY ix_watch_progress_recent (user_id, last_watched_at DESC, video_id DESC),
    KEY ix_watch_progress_video (video_id),
    CONSTRAINT fk_watch_progress_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_watch_progress_video FOREIGN KEY (video_id) REFERENCES videos (id),
    CONSTRAINT ck_watch_progress_position CHECK (position_seconds >= 0),
    CONSTRAINT ck_watch_progress_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
