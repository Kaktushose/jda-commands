package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.annotations.UnstableApi;

/// The [CommandSignature] of a user or message context command.
///
/// @param name the name of the command
@UnstableApi
public record ContextSignature(String name) implements CommandSignature { }
