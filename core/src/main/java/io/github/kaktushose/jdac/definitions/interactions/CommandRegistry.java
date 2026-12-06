package io.github.kaktushose.jdac.definitions.interactions;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandEntry;
import io.github.kaktushose.jdac.internal.register.CommandRegistryImpl;
import org.jspecify.annotations.Nullable;

import java.util.List;

/// Maps the commands known to Discord to the [CommandDefinition]s executing them.
///
/// Commands defined in code are added at startup. If their [CommandScope] is [CommandScope#GUILD], their guilds are
/// decided by the [io.github.kaktushose.jdac.scope.GuildScopeProvider] at every update.
///
/// Commands registered at runtime are executed by methods annotated with
/// [`@Command(dynamic = true)`][io.github.kaktushose.jdac.annotations.interactions.Command#dynamic()]. They are stored
/// per guild and root name, global ones per root name, thus each guild can have its own command with the same name. A
/// root name of a command type is either used by global commands or by guild commands, but never by both, and never by
/// a command defined in code and a command registered at runtime.
///
/// Registering and unregistering doesn't update the commands at Discord right away. The registry records the guilds
/// whose commands changed and whether global commands changed. Afterwards
/// [io.github.kaktushose.jdac.JDACommands#updateGuildCommands()] updates the changed guilds, or every guild if commands
/// defined in code use [CommandScope#GUILD], and [io.github.kaktushose.jdac.JDACommands#updateGlobalCommands()] updates
/// the global commands. A [CommandSession] records its own changes and sends them when it is flushed or closed:
///
/// ```java
/// try (CommandSession session = jdaCommands.commands().session()) {
///     session.register(Set.of(guildId), new CommandSpec("docs install", "How to install", target));
///     session.unregister(otherGuildId, "old");
/// }
/// ```
///
/// This registry is thread safe.
@UnstableApi
public sealed interface CommandRegistry extends CommandWriter permits CommandRegistryImpl {

    /// Opens a [CommandSession] that records its own changes and sends them to Discord when it is flushed or closed.
    ///
    /// @return a new [CommandSession]
    CommandSession session();

    /// Gets the [CommandEntry]s of all commands, the ones defined in code and the ones registered at runtime for any
    /// guild or globally. A runtime command registered for several guilds in one registration is contained once.
    ///
    /// @return an unmodifiable [List] of [CommandEntry]s
    List<CommandEntry> entries();

    /// Whether a root name is used by a command defined in code, by a global runtime command or by a runtime command of
    /// the given guild.
    ///
    /// @param guild the id of the guild or `null` to only check commands defined in code and global runtime commands
    /// @param root  the root name
    /// @return `true` if the root name is used
    boolean isTaken(@Nullable Long guild, String root);
}
