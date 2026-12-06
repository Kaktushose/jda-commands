package io.github.kaktushose.jdac.definitions.interactions;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.internal.register.CommandSessionImpl;

/// A [CommandWriter] that registers and unregisters runtime commands at the [CommandRegistry] and records which guilds
/// and whether the global commands changed. [#flush()] and [#close()] send one update per changed guild and one for the
/// global commands to Discord, thus many changes cost one request per guild.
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
public sealed interface CommandSession extends CommandWriter, AutoCloseable permits CommandSessionImpl {

    /// Sends one update for every guild whose runtime commands changed through this session since the last flush and
    /// one for the global commands if they changed. Does nothing if nothing changed. The session stays open.
    ///
    /// @throws IllegalStateException if this session is closed or if [io.github.kaktushose.jdac.JDACommands] isn't
    ///                               started yet
    void flush();

    /// Flushes the changes and closes this session. Closing a closed session does nothing.
    ///
    /// @throws IllegalStateException if [io.github.kaktushose.jdac.JDACommands] isn't started yet
    @Override
    void close();
}
