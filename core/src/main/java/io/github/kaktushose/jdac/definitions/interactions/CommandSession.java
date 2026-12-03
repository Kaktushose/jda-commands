package io.github.kaktushose.jdac.definitions.interactions;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandSpec;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandTarget;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;

import java.util.Map;
import java.util.Set;

/// Registers and unregisters runtime commands at the [CommandRegistry] and records which guilds and whether the global
/// commands changed. [#flush()] and [#close()] send one update per changed guild and one for the global commands to
/// Discord, thus many changes cost one request per guild.
///
/// The changes take effect in the [CommandRegistry] immediately, only the update at Discord waits for the flush.
/// Changes made through a session aren't recorded for [io.github.kaktushose.jdac.JDACommands#updateGuildCommands()],
/// except guilds whose update had to be postponed because they weren't cached.
/// [io.github.kaktushose.jdac.JDACommands#updateGlobalCommands()] always sends every global command.
///
/// A session is meant to be used by one thread. Changes made by another thread while the session is being closed may
/// not be sent.
///
/// ```java
/// try (CommandSession session = jdaCommands.commands().session()) {
///     session.register(Set.of(guildId), new CommandSpec("docs install", "How to install", target));
///     session.unregister(otherGuildId, "old");
/// }
/// ```
@UnstableApi
public final class CommandSession implements AutoCloseable {

    private final CommandRegistry registry;
    private final CommandLog changes = new CommandLog();
    private volatile boolean closed;

    CommandSession(CommandRegistry registry) {
        this.registry = registry;
    }

    /// Registers a slash command whose options are the parameters of the methods the [CommandSpec]s reference.
    ///
    /// @param guilds the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @param specs  the [CommandSpec]s of the command
    /// @throws IllegalArgumentException    if no [CommandSpec] is given
    /// @throws InvalidDeclarationException if the command isn't valid
    /// @throws ConfigurationException      if the root name is already used
    /// @throws IllegalStateException       if this session is closed
    /// @see CommandRegistry#register(Set, CommandSpec...)
    public void register(Set<Long> guilds, CommandSpec... specs) {
        open();
        registry.register(changes, guilds, specs);
    }

    /// Registers a command built as JDA [CommandData] and executed by the given method.
    ///
    /// @param guilds the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @param data   the [CommandData] of the command, without sub commands
    /// @param target the [CommandTarget] executing the command
    /// @throws InvalidDeclarationException if the command isn't valid
    /// @throws ConfigurationException      if the name is already used
    /// @throws IllegalStateException       if this session is closed
    /// @see CommandRegistry#register(Set, CommandData, CommandTarget)
    public void register(Set<Long> guilds, CommandData data, CommandTarget target) {
        open();
        registry.register(changes, guilds, data, target);
    }

    /// Registers a slash command with sub commands built as JDA [SlashCommandData].
    ///
    /// @param guilds  the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @param data    the [SlashCommandData] of the command
    /// @param targets the [CommandTarget]s by the full names of the sub commands
    /// @throws InvalidDeclarationException if the command isn't valid
    /// @throws ConfigurationException      if the name is already used
    /// @throws IllegalStateException       if this session is closed
    /// @see CommandRegistry#register(Set, SlashCommandData, Map)
    public void register(Set<Long> guilds, SlashCommandData data, Map<String, CommandTarget> targets) {
        open();
        registry.register(changes, guilds, data, targets);
    }

    /// Unregisters every global runtime command with the given root name.
    ///
    /// @param root the root name of the command
    /// @return `true` if a global runtime command with the given root name was registered
    /// @throws IllegalStateException if this session is closed
    /// @see CommandRegistry#unregister(String)
    public boolean unregister(String root) {
        open();
        return registry.unregister(changes, null, root);
    }

    /// Unregisters every runtime command with the given root name for the given guild.
    ///
    /// @param guild the id of the guild
    /// @param root  the root name of the command
    /// @return `true` if a runtime command with the given root name was registered for the guild
    /// @throws IllegalStateException if this session is closed
    /// @see CommandRegistry#unregister(long, String)
    public boolean unregister(long guild, String root) {
        open();
        return registry.unregister(changes, guild, root);
    }

    /// Sends one update for every guild whose runtime commands changed through this session since the last flush and
    /// one for the global commands if they changed. Does nothing if nothing changed. The session stays open.
    ///
    /// @throws IllegalStateException if this session is closed or if [io.github.kaktushose.jdac.JDACommands] isn't
    ///                               started yet
    public void flush() {
        open();
        registry.flush(changes);
    }

    /// Flushes the changes and closes this session. Closing a closed session does nothing.
    ///
    /// @throws IllegalStateException if [io.github.kaktushose.jdac.JDACommands] isn't started yet
    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        registry.flush(changes);
    }

    private void open() {
        if (closed) {
            throw new IllegalStateException("The session is closed");
        }
    }
}
