package com.hj802.ott.catalog.repository;

import com.hj802.ott.catalog.entity.Genre;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.repository.Repository;

public interface GenreRepository extends Repository<Genre, Long> {
  /** A Slice fetches size + 1 rows to set hasNext and runs no COUNT query. */
  Slice<Genre> findAllBy(Pageable pageable);
}
