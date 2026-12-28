package io.github.kaktushose.jdac.definitions.interactions;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandEntry;
import io.github.kaktushose.jdac.internal.register.CommandRegistryImpl;
import net.dv8tion.jda.api.entities.Guild;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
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
/// Runtime commands are registered and unregistered through a [CommandSession]. It records the guilds whose commands
/// changed and whether global commands changed, and sends one update per changed guild when it is flushed or closed:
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
public sealed interface CommandRegistry permits CommandRegistryImpl {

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

    /// Updates all global commands, the ones defined in code with [CommandScope#GLOBAL] and the ones registered at
    /// runtime.
    ///
    /// The update is built and sent on a separate thread, one after another in the order the updates were requested.
    /// This method waits until Discord answered and throws the failure of the update. Inside an interaction controller
    /// method, defer the reply first.
    ///
    /// @throws IllegalStateException if [io.github.kaktushose.jdac.JDACommands] isn't started yet or if it is shut down
    void updateGlobalCommands();

    /// Updates the guild commands of every guild whose update was postponed because it wasn't cached when a
    /// [CommandSession] was flushed. If commands defined in code use [CommandScope#GUILD], every cached guild is
    /// updated, as the [io.github.kaktushose.jdac.scope.GuildScopeProvider] may assign them to other guilds than
    /// before.
    ///
    /// The update is built and sent on a separate thread, one after another in the order the updates were requested.
    /// This method waits until Discord answered and throws the failure of the update. Inside an interaction controller
    /// method, defer the reply first.
    ///
    /// @throws IllegalStateException if [io.github.kaktushose.jdac.JDACommands] isn't started yet or if it is shut down
    void updateGuildCommands();

    /// Updates the guild commands of the given [Guild]s, the ones defined in code with [CommandScope#GUILD] and the ones
    /// registered at runtime. The given guilds count as updated, they are no longer postponed.
    ///
    /// The update is built and sent on a separate thread, one after another in the order the updates were requested.
    /// This method waits until Discord answered and throws the failure of the update. Inside an interaction controller
    /// method, defer the reply first.
    ///
    /// @param guilds a [Collection] of guilds to update
    /// @throws IllegalStateException if [io.github.kaktushose.jdac.JDACommands] isn't started yet or if it is shut down
    void updateGuildCommands(Collection<Guild> guilds);
}
