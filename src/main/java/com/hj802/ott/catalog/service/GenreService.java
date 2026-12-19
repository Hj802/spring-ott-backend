package com.hj802.ott.catalog.service;

import com.hj802.ott.catalog.dto.GenreResponse;
import com.hj802.ott.catalog.entity.Genre;
import com.hj802.ott.catalog.repository.GenreRepository;
import com.hj802.ott.global.web.PageQuery;
import com.hj802.ott.global.web.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GenreService {
  private static final Sort NAME_ORDER = Sort.by("name", "id");

  private final GenreRepository genreRepository;

  public GenreService(GenreRepository genreRepository) {
    this.genreRepository = genreRepository;
  }

  /** All genres, including ones without works, so the search screen can offer every choice. */
  @Transactional(readOnly = true)
  public PageResponse<GenreResponse> findGenres(PageQuery page) {
    Slice<Genre> slice =
        genreRepository.findAllBy(PageRequest.of(page.page(), page.size(), NAME_ORDER));
    return new PageResponse<>(
        slice.map(genre -> new GenreResponse(genre.getId(), genre.getName())).getContent(),
        page.page(),
        page.size(),
        slice.hasNext());
  }
}
