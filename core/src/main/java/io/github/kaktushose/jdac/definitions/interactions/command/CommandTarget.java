package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.annotations.UnstableApi;

/// References a method annotated with
/// [`@Command(dynamic = true)`][io.github.kaktushose.jdac.annotations.interactions.Command#dynamic()] that executes a
/// command registered at runtime.
///
/// @param origin the [Class] declaring the method, annotated with
///               [`@Interaction`][io.github.kaktushose.jdac.annotations.interactions.Interaction]
/// @param method the name of the method
@UnstableApi
public record CommandTarget(Class<?> origin, String method) {

    /// Creates a new [CommandTarget].
    ///
    /// @param origin the [Class] declaring the method
    /// @param method the name of the method
    /// @return the [CommandTarget]
    public static CommandTarget of(Class<?> origin, String method) {
        return new CommandTarget(origin, method);
    }
}
