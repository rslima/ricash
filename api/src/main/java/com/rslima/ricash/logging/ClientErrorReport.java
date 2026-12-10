package com.rslima.ricash.logging;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * One frontend error. The frontend cuts the message and stack to these
 * limits, and the route is a path alone: a query string can carry search
 * text, and the sign-in callback's carries the authorization code.
 */
public record ClientErrorReport(
        @NotNull
        ClientErrorKind kind,

        @NotBlank
        @Size(max = 500)
        String message,

        @Size(max = 4000)
        String stack,

        @NotBlank
        @Size(max = 200)
        @Pattern(regexp = "/[^?#\\s]*", message = "must be a path, without query string or fragment")
        String route,

        @Size(max = 40)
        @Pattern(regexp = "[\\w.:+-]*", message = "must be a build identifier")
        String release,

        @NotNull
        @Pattern(regexp = ClientErrorReport.PLATFORMS, message = "must be web, android or ios")
        String platform
) {

    /** The accepted platforms, as a regex alternation. */
    public static final String PLATFORMS = "web|android|ios";
}
