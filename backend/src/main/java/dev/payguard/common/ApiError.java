package dev.payguard.common;

import java.time.Instant;
import java.util.Map;

/** The one error format returned by the whole API. Never contains stack traces or internals. */
public record ApiError(Instant timestamp, int status, String error, String message, String path,
                       String correlationId, Map<String, String> fieldErrors) { }
