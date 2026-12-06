package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Thread-safe cache of template listings, one entry per (server, template packages, root).
 *
 * Stale-while-revalidate: an entry is never thrown away because of age. The menu always shows the
 * last known listing immediately; when it is older than the TTL a background refresh replaces it.
 * Listings survive Designer restarts ({@link #toJson()} / {@link #restore(String)}), so even the very
 * first right-click after a restart shows the templates without waiting for the server.
 * Failures are cached too, with a short TTL, so an unreachable server is not hit on every right-click.
 */
public final class TemplateCache {

    public static final long DEFAULT_TTL_MS = 30_000L;
    public static final long ERROR_TTL_MS = 15_000L;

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
    private final ConcurrentHashMap<String, CountDownLatch> loading = new ConcurrentHashMap<>();
    private final long ttlMs;
    private final LongSupplier clock;
    private volatile Runnable onChange;

    public TemplateCache() {
        this(DEFAULT_TTL_MS, System::currentTimeMillis);
    }

    public TemplateCache(long ttlMs, LongSupplier clock) {
        this.ttlMs = ttlMs;
        this.clock = clock;
    }

    /** Called (from the loading thread) after a listing is stored: used to persist the cache. */
    public void setOnChange(Runnable r) {
        this.onChange = r;
    }

    public static String key(String serverId, String templatePackages, String root) {
        return serverId + "|" + normalize(templatePackages) + "|" + normalize(root);
    }

    private static String normalize(String s) {
        return s == null ? "" : s.replace(" ", "").trim();
    }

    /** Last known entry (possibly stale), or null if never loaded. */
    public Entry get(String key) {
        return entries.get(key);
    }

    /** True when the entry should be refreshed in the background (or is missing). */
    public boolean isStale(Entry e) {
        if (e == null) {
            return true;
        }
        return clock.getAsLong() - e.createdAt > (e.isError() ? ERROR_TTL_MS : ttlMs);
    }

    public void putListing(String key, AdminApi.Listing listing, ServerInfo info) {
        entries.put(key, new Entry(listing, info, null, clock.getAsLong()));
        Runnable r = onChange;
        if (r != null) {
            r.run();
        }
    }

    /**
     * Stores a failure. A previous successful listing is kept if the failure is transient
     * (server unreachable) so the menu keeps working offline; definitive answers replace it.
     */
    public void putError(String key, Exception error, boolean replaceListing) {
        Entry old = entries.get(key);
        if (!replaceListing && old != null && !old.isError()) {
            entries.put(key, new Entry(old.listing, old.serverInfo, null, clock.getAsLong() - ttlMs + ERROR_TTL_MS));
            return;
        }
        entries.put(key, new Entry(null, null, error, clock.getAsLong()));
    }

    /**
     * Marks a key as loading. Returns false if a load for that key is already running, so only one
     * background job per key is started.
     */
    public boolean tryStartLoading(String key) {
        return loading.putIfAbsent(key, new CountDownLatch(1)) == null;
    }

    public void finishLoading(String key) {
        CountDownLatch l = loading.remove(key);
        if (l != null) {
            l.countDown();
        }
    }

    public boolean isLoading(String key) {
        return loading.containsKey(key);
    }

    /** Waits up to {@code timeoutMs} for a running load of {@code key}. Returns the entry (or null). */
    public Entry await(String key, long timeoutMs) {
        CountDownLatch l = loading.get(key);
        if (l != null) {
            try {
                l.await(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return entries.get(key);
    }

    /** Forgets one key ("Refresh Templates"). */
    public void invalidate(String key) {
        entries.remove(key);
    }

    /** Forgets everything (preferences changed). */
    public void clear() {
        entries.clear();
    }

    // ---------------------------------------------------------- persistence

    /** Successful listings as JSON (errors are not persisted). */
    public String toJson() {
        List<Object> out = new ArrayList<>();
        for (Map.Entry<String, Entry> e : entries.entrySet()) {
            Entry v = e.getValue();
            if (v.isError() || v.listing == null) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", e.getKey());
            m.put("createdAt", String.valueOf(v.createdAt));
            m.put("listing", v.listing.raw);
            out.add(m);
        }
        return Json.write(out);
    }

    /** Restores listings saved by {@link #toJson()}; they are stale, so the first use refreshes them. */
    @SuppressWarnings("unchecked")
    public int restore(String json) {
        int n = 0;
        Object parsed;
        try {
            parsed = Json.parse(json);
        } catch (IllegalArgumentException e) {
            return 0;
        }
        if (!(parsed instanceof List)) {
            return 0;
        }
        for (Object o : (List<Object>) parsed) {
            if (!(o instanceof Map)) {
                continue;
            }
            Map<String, Object> m = (Map<String, Object>) o;
            Object listing = m.get("listing");
            String key = Json.str(m, "key");
            if (key.isEmpty() || !(listing instanceof Map)) {
                continue;
            }
            long created;
            try {
                created = Long.parseLong(Json.str(m, "createdAt"));
            } catch (NumberFormatException e) {
                created = 0;
            }
            // Never fresher than "just expired": a restored listing is always revalidated once.
            created = Math.min(created, clock.getAsLong() - ttlMs - 1);
            entries.putIfAbsent(key, new Entry(AdminApi.Listing.fromResponse((Map<String, Object>) listing), null, null,
                    created));
            n++;
        }
        return n;
    }
}
