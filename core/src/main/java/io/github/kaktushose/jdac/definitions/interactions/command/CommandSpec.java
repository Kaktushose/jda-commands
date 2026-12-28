package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import org.jspecify.annotations.Nullable;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// Defines a slash command registered at runtime by its name and description. Its options are the parameters of the
/// method the [CommandTarget] references.
///
/// The name can define sub commands and sub command groups, for example `docs install` or `docs setup linux`. A spec
/// with only the root name and no target sets the description of the root command of such sub commands. Each label may
/// only contain lowercase letters `a-z`, digits, `-` and `_`, labels are separated by a single space.
///
/// @param name        the full name of the command
/// @param description the description of the command
/// @param target      the [CommandTarget] executing the command or `null` for the root of sub commands
@UnstableApi
public record CommandSpec(String name, String description, @Nullable CommandTarget target) {

    /// Checks that only a spec with a root name has no target.
    ///
    /// @throws InvalidDeclarationException if the target is `null` and the name has more than one label
    public CommandSpec {
        if (target == null && name.contains(" ")) {
            throw new InvalidDeclarationException("command-spec-root", entry("name", name.split(" ")[0]));
        }
    }

    /// Creates a new [CommandSpec] executed by the given method.
    ///
    /// @param name        the full name of the command
    /// @param description the description of the command
    /// @param origin      the [Class] declaring the method
    /// @param method      the name of the method
    public CommandSpec(String name, String description, Class<?> origin, String method) {
        this(name, description, new CommandTarget(origin, method));
    }

    /// Creates a new [CommandSpec] that sets the description of the root command of sub commands.
    ///
    /// @param name        the root name
    /// @param description the description of the root command
    /// @return the [CommandSpec]
    public static CommandSpec root(String name, String description) {
        return new CommandSpec(name, description, null);
    }
}
