package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.definitions.interactions.CommandRegistry;
import net.dv8tion.jda.api.interactions.commands.Command;

/// A command registered at the [CommandRegistry] and the [CommandDefinition] executing it.
///
/// Commands defined in code take name and description from the [CommandSignature] of their definition, commands
/// registered at runtime from their registration. The definition itself never changes.
///
/// @param name        the full name of the command, including the names of its sub command group and sub command
/// @param description the description of a slash command, empty for context commands
/// @param type        the [Command.Type] of the command
/// @param definition  the [CommandDefinition] executing the command
@UnstableApi
public record CommandEntry(String name, String description, Command.Type type, CommandDefinition definition) {

    /// Checks that the [Command.Type] matches the one of the [CommandDefinition].
    ///
    /// @throws IllegalArgumentException if the types differ
    public CommandEntry {
        if (type != definition.commandType()) {
            throw new IllegalArgumentException("%s is a %s command, not a %s command".formatted(definition.displayName(), definition.commandType(), type));
        }
    }

    /// Creates the entry of a [CommandDefinition] that has a [CommandSignature].
    ///
    /// @param definition the [CommandDefinition]
    /// @return the [CommandEntry]
    /// @throws IllegalArgumentException if the definition has no [CommandSignature]
    public static CommandEntry of(CommandDefinition definition) {
        return switch (definition.signature()) {
            case SlashSignature(String name, String description) ->
                    new CommandEntry(name, description, definition.commandType(), definition);
            case ContextSignature(String name) -> new CommandEntry(name, "", definition.commandType(), definition);
            case null -> throw new IllegalArgumentException("%s has no signature".formatted(definition.displayName()));
        };
    }

    /// The name shown in messages, with a leading `/` for slash commands.
    ///
    /// @return the display name
    public String displayName() {
        return type == Command.Type.SLASH ? "/" + name : name;
    }

    /// The root name of the command. For slash commands this is the first label of the name, for context commands the
    /// whole name.
    ///
    /// @return the root name
    public String root() {
        return type == Command.Type.SLASH ? name.split(" ")[0] : name;
    }
}
