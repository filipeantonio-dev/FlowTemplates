package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.Map;

/**
 * Something that can invoke an Integration Server service: the Designer's own server session
 * (preferred, no extra configuration) or an HTTP connection profile (fallback / Local Service
 * Development). Implementations block: never call from the UI thread.
 */
public interface IsInvoker {

    /** Invokes {@code folder:service} with a JSON-like pipeline (String, Map, List of Map/String). */
    Map<String, Object> invoke(String fullServiceName, Map<String, Object> input, int readTimeoutMs)
            throws IsClientException;

    /** Stable identity of the server/user, used as cache key. */
    String id();

    /** Human label, e.g. "Designer server 'Default' (localhost:5555)". */
    String describe();

    /** Host name when known (used to decide whether the IS is on this computer), else null. */
    String host();

    default int readTimeoutMs() {
        return 30_000;
    }

    default int longTimeoutMs() {
        return 120_000;
    }
}
