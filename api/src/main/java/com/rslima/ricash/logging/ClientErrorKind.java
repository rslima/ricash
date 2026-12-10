package com.rslima.ricash.logging;

import java.util.Locale;

/** What went wrong in the frontend, as it reports to {@link ClientErrorController}. */
public enum ClientErrorKind {
    /** A component threw while rendering; the route's error boundary caught it. */
    RENDER,
    /** An uncaught exception or unhandled promise rejection. */
    UNHANDLED,
    /** A code chunk failed to load even after the stale-deploy reload. */
    CHUNK_LOAD,
    /** Token renewal failed. */
    AUTH;

    /** Metric tag value: the name in lowercase kebab case. */
    String tag() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
