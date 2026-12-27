package org.soundreach.core;

import java.util.Collection;
import java.util.Collections;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

/** Immutable, validated snapshot. Every command builds the next snapshot and swaps only on success. */
public final class RegionConfig {
    public static final int SCHEMA_VERSION = 1;
    public static final RegionConfig EMPTY = new RegionConfig(new TreeMap<>());

    private final NavigableMap<String, Region> regions;

    private RegionConfig(NavigableMap<String, Region> regions) {
        this.regions = Collections.unmodifiableNavigableMap(regions);
    }

    public static RegionConfig of(Collection<Region> values) {
        TreeMap<String, Region> map = new TreeMap<>();
        for (Region region : values) {
            Objects.requireNonNull(region, "region");
            if (map.put(region.id(), region) != null) {
                throw new ConfigException("duplicate region id: " + region.id());
            }
        }
        return new RegionConfig(map);
    }

    /** Sorted by id so tie-breaking is deterministic and serialisation is stable. */
    public SortedMap<String, Region> regions() {
        return regions;
    }

    public Optional<Region> find(String id) {
        return Optional.ofNullable(regions.get(id));
    }

    private Region require(String id) {
        Region region = regions.get(id);
        if (region == null) {
            throw new ConfigException("unknown region: " + id);
        }
        return region;
    }

    private RegionConfig replace(Region next) {
        TreeMap<String, Region> map = new TreeMap<>(regions);
        map.put(next.id(), next);
        return new RegionConfig(map);
    }

    public RegionConfig create(String id, String dimension) {
        Region.validateId(id);
        if (regions.containsKey(id)) {
            throw new ConfigException("region already exists: " + id);
        }
        return replace(new Region(id, dimension, null, 0, null, null));
    }

    public RegionConfig remove(String id) {
        require(id);
        TreeMap<String, Region> map = new TreeMap<>(regions);
        map.remove(id);
        return new RegionConfig(map);
    }

    public RegionConfig setBounds(String id, Bounds value) {
        Objects.requireNonNull(value, "bounds");
        return replace(require(id).withBounds(value));
    }

    public RegionConfig setPriority(String id, int value) {
        return replace(require(id).withPriority(value));
    }

    /** policy == null disables this sound kind in the region. */
    public RegionConfig setPolicy(String id, SoundKind kind, Policy policy) {
        return replace(require(id).withPolicy(kind, policy));
    }

    public RegionConfig updatePolicy(String id, SoundKind kind, UnaryOperator<Policy> change) {
        Region region = require(id);
        Policy current = region.policy(kind);
        if (current == null) {
            throw new ConfigException(region.id() + " has no enabled " + kind.commandName() + " policy; use enable first");
        }
        return replace(region.withPolicy(kind, change.apply(current)));
    }

    /** Highest priority wins; ascending-id iteration makes the smallest id win an equal-priority tie. */
    @Override
    public boolean equals(Object other) {
        return other instanceof RegionConfig config && regions.equals(config.regions);
    }

    @Override
    public int hashCode() {
        return regions.hashCode();
    }

    public Optional<Resolved> resolve(String dimension, int x, int y, int z, SoundKind kind) {
        Region best = null;
        Policy bestPolicy = null;
        for (Region region : regions.values()) {
            Policy policy = region.policy(kind);
            if (policy == null || !region.matches(dimension, x, y, z)) {
                continue;
            }
            if (best == null || region.priority() > best.priority()) {
                best = region;
                bestPolicy = policy;
            }
        }
        return best == null ? Optional.empty() : Optional.of(new Resolved(best, bestPolicy));
    }

    public record Resolved(Region region, Policy policy) {
    }
}
