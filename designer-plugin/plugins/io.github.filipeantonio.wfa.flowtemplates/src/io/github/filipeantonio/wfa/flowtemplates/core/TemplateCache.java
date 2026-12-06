package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * Thread-safe cache of template listings, one entry per (profile, custom packages, root), with a
 * time-to-live (60 s by default). Failures are cached too (briefly) so the menu can show the error
 * without hammering an unreachable server on every right-click.
 */
public final class TemplateCache {

    public static final long DEFAULT_TTL_MS = 60_000L;

    /** A cached result: either a listing or a failure. */
    public static final class Entry {
        public final AdminApi.Listing listing;
        public final Exception error;
        public final ServerInfo serverInfo;
        final long createdAt;

        public Entry(AdminApi.Listing listing, ServerInfo serverInfo, Exception error, long createdAt) {
            this.listing = listing;
            this.serverInfo = serverInfo;
            this.error = error;
            this.createdAt = createdAt;
        }

        public boolean isError() {
            return error != null;
        }
    }

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicBoolean> loading = new ConcurrentHashMap<>();
    private final long ttlMs;
    private final LongSupplier clock;

    public TemplateCache() {
        this(DEFAULT_TTL_MS, System::currentTimeMillis);
    }

    public TemplateCache(long ttlMs, LongSupplier clock) {
        this.ttlMs = ttlMs;
        this.clock = clock;
    }

    public static String key(IsConnection c, String customPackages, String root) {
        return c.getId() + "|" + c.baseUrl() + "|" + c.getUser() + "|" + normalize(customPackages) + "|" + normalize(root);
    }

    private static String normalize(String s) {
        return s == null ? "" : s.replace(" ", "").trim();
    }

    /** Returns a fresh entry or null if absent/expired. */
    public Entry get(String key) {
        Entry e = entries.get(key);
        if (e == null) {
            return null;
        }
        if (clock.getAsLong() - e.createdAt > ttlMs) {
            entries.remove(key, e);
            return null;
        }
        return e;
    }

    public void putListing(String key, AdminApi.Listing listing, ServerInfo info) {
        entries.put(key, new Entry(listing, info, null, clock.getAsLong()));
    }

    public void putError(String key, Exception error) {
        entries.put(key, new Entry(null, null, error, clock.getAsLong()));
    }

    /**
     * Marks a key as loading. Returns false if a load for that key is already running, so only one
     * background job per key is started.
     */
    public boolean tryStartLoading(String key) {
        return loading.computeIfAbsent(key, k -> new AtomicBoolean()).compareAndSet(false, true);
    }

    public void finishLoading(String key) {
        AtomicBoolean b = loading.get(key);
        if (b != null) {
            b.set(false);
        }
    }

    public boolean isLoading(String key) {
        AtomicBoolean b = loading.get(key);
        return b != null && b.get();
    }

    /** "Refresh Templates". */
    public void clear() {
        entries.clear();
    }
}
