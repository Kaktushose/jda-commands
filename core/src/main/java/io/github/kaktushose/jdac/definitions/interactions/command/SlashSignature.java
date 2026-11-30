package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.annotations.UnstableApi;

/// The [CommandSignature] of a slash command.
///
/// @param name        the full name of the command, including the names of its sub command group and sub command
/// @param description the description of the command
@UnstableApi
public record SlashSignature(String name, String description) implements CommandSignature { }
