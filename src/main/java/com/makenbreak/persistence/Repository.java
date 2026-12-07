package com.makenbreak.persistence;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Generic storage of entities (the Repository pattern). The rest of the server only knows this
 * interface, so the JSON files could be replaced by a SQL database without touching the services.
 *
 * @param <T> the entity type
 */
public interface Repository<T extends Identifiable> {

    Optional<T> findById(String id);

    List<T> findAll();

    List<T> findWhere(Predicate<T> filter);

    /** Inserts or replaces the entity with the same id. */
    T save(T entity);

    boolean delete(String id);

    int count();
}
