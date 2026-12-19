package com.hj802.ott.catalog.service;

import com.hj802.ott.catalog.dto.GenreResponse;
import com.hj802.ott.catalog.entity.Genre;
import com.hj802.ott.catalog.repository.AdminGenreRepository;
import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import com.hj802.ott.global.exception.MySqlErrors;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Admin genre management. Name uniqueness is decided by the UNIQUE key (also for two concurrent
 * requests). A genre is deleted only when no work links it; the delete holds the genre row lock
 * while it checks, and linking takes a shared lock on the same row, so the two cannot interleave.
 *
 * <p>Genre names are not part of the cached list cards, and an unlinked genre filters to nothing,
 * so these changes do not clear the work list cache.
 */
@Service
public class AdminGenreService {
  private final AdminGenreRepository repository;
  private final AdminTransactions transactions;

  public AdminGenreService(AdminGenreRepository repository, AdminTransactions transactions) {
    this.repository = repository;
    this.transactions = transactions;
  }

  public GenreResponse create(String name) {
    return uniqueName(
        () ->
            transactions.execute(
                () -> {
                  Genre genre = repository.insert(Genre.named(name));
                  return new GenreResponse(genre.getId(), genre.getName());
                }));
  }

  public GenreResponse rename(long genreId, String name) {
    return uniqueName(
        () ->
            transactions.execute(
                () -> {
                  Genre genre = lockOrNotFound(genreId);
                  genre.rename(name);
                  repository.flush();
                  return new GenreResponse(genre.getId(), genre.getName());
                }));
  }

  public void delete(long genreId) {
    try {
      transactions.run(
          () -> {
            Genre genre = lockOrNotFound(genreId);
            if (repository.isLinked(genreId)) {
              throw new ApiException(ErrorCode.RESOURCE_IN_USE);
            }
            repository.delete(genre);
          });
    } catch (DataIntegrityViolationException exception) {
      if (MySqlErrors.is(exception, MySqlErrors.ROW_IS_REFERENCED)) {
        throw new ApiException(ErrorCode.RESOURCE_IN_USE);
      }
      throw exception;
    }
  }

  private Genre lockOrNotFound(long genreId) {
    return repository.lock(genreId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
  }

  private static GenreResponse uniqueName(Supplier<GenreResponse> change) {
    try {
      return change.get();
    } catch (DataIntegrityViolationException exception) {
      if (MySqlErrors.is(exception, MySqlErrors.DUPLICATE_KEY)) {
        throw new ApiException(ErrorCode.GENRE_NAME_TAKEN);
      }
      throw exception;
    }
  }
}
