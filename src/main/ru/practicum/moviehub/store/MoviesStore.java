package ru.practicum.moviehub.store;

import ru.practicum.moviehub.model.Movie;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

public class MoviesStore {
    private final Map<Long, Movie> storage = new ConcurrentHashMap<>();
    private final AtomicLong idSequence = new AtomicLong(0);

    public Movie add(Movie movie) {
        long newId = idSequence.incrementAndGet();
        movie.setId(newId);
        storage.put(newId, movie);
        return movie;
    }

    public List<Movie> findAll() {
        return new ArrayList<>(storage.values());
    }

    public List<Movie> findByYear(int year) {
        return storage.values().stream()
                .filter(m -> m.getYear() == year)
                .collect(Collectors.toList());
    }

    public Optional<Movie> findById(long id) {
        return Optional.ofNullable(storage.get(id));
    }

    public boolean deleteById(long id) {
        return storage.remove(id) != null;
    }

    public void clear() {
        storage.clear();
        idSequence.set(0);
    }
}