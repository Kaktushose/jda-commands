package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.annotations.UnstableApi;

/// The part of a command that is shown at Discord and that a user invokes it by. A [CommandDefinition] without a
/// signature gets it when it is registered at runtime.
///
/// @see SlashSignature
/// @see ContextSignature
@UnstableApi
public sealed interface CommandSignature permits SlashSignature, ContextSignature {

    /// The full name of the command, including the names of its sub command group and sub command.
    ///
    /// @return the name
    String name();
}
