package com.hj802.ott.catalog.repository;

import static com.hj802.ott.catalog.entity.QWorkGenre.workGenre;

import com.hj802.ott.catalog.entity.Genre;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** Admin writes of genres. Each write flushes so UNIQUE/FK failures surface here. */
@Repository
public class AdminGenreRepository {
  private final EntityManager entityManager;
  private final JPAQueryFactory queryFactory;

  public AdminGenreRepository(EntityManager entityManager, JPAQueryFactory queryFactory) {
    this.entityManager = entityManager;
    this.queryFactory = queryFactory;
  }

  public Genre insert(Genre genre) {
    entityManager.persist(genre);
    entityManager.flush();
    return genre;
  }

  /** {@code SELECT ... FOR UPDATE} on one genre row. */
  public Optional<Genre> lock(long genreId) {
    return Optional.ofNullable(
        entityManager.find(Genre.class, genreId, LockModeType.PESSIMISTIC_WRITE));
  }

  public boolean isLinked(long genreId) {
    return queryFactory
            .selectOne()
            .from(workGenre)
            .where(workGenre.id.genreId.eq(genreId))
            .fetchFirst()
        != null;
  }

  public void flush() {
    entityManager.flush();
  }

  public void delete(Genre lockedGenre) {
    entityManager.remove(lockedGenre);
    entityManager.flush();
  }
}
