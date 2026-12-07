package com.makenbreak.persistence;

import com.makenbreak.json.Json;
import com.makenbreak.json.JsonObject;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * A {@link Repository} kept in memory and saved to one JSON file after every change.
 * Writes go to a temporary file first and are then moved over the old one, so a crash
 * never leaves a half-written file.
 * <p>
 * Template Method pattern: this class does all the file work; a subclass only says how one
 * entity becomes JSON and back ({@link #toJson} / {@link #fromJson}).
 */
public abstract class JsonFileRepository<T extends Identifiable> implements Repository<T> {

    private final Path file;
    private final Map<String, T> items = new LinkedHashMap<>();

    protected JsonFileRepository(Path file) {
        this.file = file;
        load();
    }

    /** How one entity is written. */
    protected abstract Map<String, Object> toJson(T entity);

    /** How one entity is read back. */
    protected abstract T fromJson(JsonObject json);

    @Override
    public synchronized Optional<T> findById(String id) { return Optional.ofNullable(items.get(id)); }

    @Override
    public synchronized List<T> findAll() { return new ArrayList<>(items.values()); }

    @Override
    public synchronized List<T> findWhere(Predicate<T> filter) {
        return items.values().stream().filter(filter).toList();
    }

    @Override
    public synchronized T save(T entity) {
        items.put(entity.id(), entity);
        flush();
        return entity;
    }

    @Override
    public synchronized boolean delete(String id) {
        boolean removed = items.remove(id) != null;
        if (removed) flush();
        return removed;
    }

    @Override
    public synchronized int count() { return items.size(); }

    /** Removes entities in bulk (one file write), e.g. to keep a log short. */
    protected synchronized void deleteWhere(Predicate<T> filter) {
        if (items.values().removeIf(filter)) flush();
    }

    @SuppressWarnings("unchecked")
    private void load() {
        if (!Files.exists(file)) return;
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (text.isBlank()) return;
            for (Object o : (List<Object>) Json.parse(text)) {
                T entity = fromJson(new JsonObject((Map<String, Object>) o));
                items.put(entity.id(), entity);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + file, e);
        }
    }

    private void flush() {
        List<Object> all = new ArrayList<>();
        for (T t : items.values()) all.add(toJson(t));
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, Json.write(all), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write " + file, e);
        }
    }
}
