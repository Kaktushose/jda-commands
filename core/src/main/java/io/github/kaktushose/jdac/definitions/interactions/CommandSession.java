package io.github.kaktushose.jdac.definitions.interactions;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandSpec;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandTarget;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.internal.register.CommandSessionImpl;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Set;

/// Registers and unregisters runtime commands at the [CommandRegistry] and records which guilds and whether the global
/// commands changed. [#flush()] and [#close()] send one update per changed guild and one for the global commands to
/// Discord, thus many changes cost one request per guild. Runtime commands are only registered and unregistered through
/// a session.
///
/// The changes take effect in the [CommandRegistry] immediately, only the update at Discord waits for the flush.
/// Guilds whose update had to be postponed because they weren't cached are sent by the next
/// [CommandRegistry#updateGuildCommands()].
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
public sealed interface CommandSession extends AutoCloseable permits CommandSessionImpl {

    /// Registers a slash command whose options are the parameters of the methods the [CommandSpec]s reference. All
    /// specs share one root name and form one command, the names can define sub commands and sub command groups.
    ///
    /// The command gets registered for the given guilds or as a global command if `guilds` is `null`. An empty [Set]
    /// registers nothing.
    ///
    /// @param guilds the ids of the guilds to register the command for or `null` for a global command
    /// @param specs  the [CommandSpec]s of the command
    /// @throws IllegalArgumentException    if no [CommandSpec] is given
    /// @throws InvalidDeclarationException if a name breaks the rules of [CommandSpec], if the specs don't share one root
    ///                                     name, if a target isn't a dynamic slash command method or if Discord doesn't
    ///                                     accept the command
    /// @throws ConfigurationException      if a command defined in code uses the root name or if a runtime command with
    ///                                     the same root name is already registered for one of the guilds or in the
    ///                                     other [CommandScope], or if the command would exceed the
    ///                                     number of commands Discord allows per guild or globally
    /// @throws IllegalStateException      if this session is closed
    void register(@Nullable Set<Long> guilds, CommandSpec... specs);

    /// Registers a command built as JDA [CommandData] and executed by the given method. Use this for commands whose
    /// options are only known at runtime, the method then only takes a
    /// [io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent] and reads the options with
    /// [io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent#option(String, Class)].
    /// User and message context commands are registered with this method as well, their method takes the target as
    /// usual.
    ///
    /// The [CommandData] is sent to Discord as given, thus contexts, integration types, NSFW and default permissions
    /// must be set on it. The [`@CommandConfig`][io.github.kaktushose.jdac.annotations.interactions.CommandConfig] of
    /// the method isn't applied.
    ///
    /// The command gets registered for the given guilds or as a global command if `guilds` is `null`. An empty [Set]
    /// registers nothing.
    ///
    /// @param guilds the ids of the guilds to register the command for or `null` for a global command
    /// @param data   the [CommandData] of the command, without sub commands
    /// @param target the [CommandTarget] executing the command
    /// @throws InvalidDeclarationException if the command has sub commands, if the target isn't a dynamic command
    ///                                     method of the same command type or if the target of a slash command
    ///                                     declares options
    /// @throws ConfigurationException      if a command defined in code uses the name or if a runtime command with the
    ///                                     same name is already registered for one of the guilds or in the other
    ///                                     [CommandScope], or if the command would exceed the
    ///                                     number of commands Discord allows per guild or globally
    /// @throws IllegalStateException      if this session is closed
    void register(@Nullable Set<Long> guilds, CommandData data, CommandTarget target);

    /// Registers a slash command with sub commands built as JDA [SlashCommandData]. Each sub command is executed by
    /// the method of its [CommandTarget], those methods only take a
    /// [io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent] and read the options with
    /// [io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent#option(String, Class)].
    ///
    /// The [SlashCommandData] is sent to Discord as given, thus contexts, integration types, NSFW and default
    /// permissions must be set on it. The
    /// [`@CommandConfig`][io.github.kaktushose.jdac.annotations.interactions.CommandConfig] of the methods isn't
    /// applied.
    ///
    /// The command gets registered for the given guilds or as a global command if `guilds` is `null`. An empty [Set]
    /// registers nothing.
    ///
    /// @param guilds  the ids of the guilds to register the command for or `null` for a global command
    /// @param data    the [SlashCommandData] of the command
    /// @param targets the [CommandTarget]s by the full names of the sub commands, every sub command needs exactly
    ///                one
    /// @throws InvalidDeclarationException if the targets don't match the sub commands, if a target isn't a dynamic
    ///                                     slash command method or if it declares options
    /// @throws ConfigurationException      if a command defined in code uses the name or if a runtime command with the
    ///                                     same name is already registered for one of the guilds or in the other
    ///                                     [CommandScope], or if the command would exceed the
    ///                                     number of commands Discord allows per guild or globally
    /// @throws IllegalStateException      if this session is closed
    void register(@Nullable Set<Long> guilds, SlashCommandData data, Map<String, CommandTarget> targets);

    /// Unregisters every global runtime command with the given root name, including all its sub commands and the
    /// context commands of that name. Commands defined in code can't be unregistered.
    ///
    /// @param root the root name of the command
    /// @return `true` if a global runtime command with the given root name was registered
    /// @throws IllegalStateException if this session is closed
    boolean unregisterGlobal(String root);

    /// Unregisters every runtime command with the given root name, globally and for every guild, including all its sub
    /// commands and the context commands of that name. Commands defined in code can't be unregistered.
    ///
    /// @param root the root name of the command
    /// @return `true` if a runtime command with the given root name was registered globally or for any guild
    /// @throws IllegalStateException if this session is closed
    boolean unregister(String root);

    /// Unregisters every runtime command with the given root name for the given guild, including all its sub commands
    /// and the context commands of that name. The command stays registered for its other guilds. Commands defined in
    /// code can't be unregistered.
    ///
    /// @param guild the id of the guild
    /// @param root  the root name of the command
    /// @return `true` if a runtime command with the given root name was registered for the guild
    /// @throws IllegalStateException if this session is closed
    boolean unregister(long guild, String root);

    /// Sends one update for every guild whose runtime commands changed through this session since the last flush and
    /// one for the global commands if they changed. Does nothing if nothing changed. The session stays open.
    ///
    /// The updates are built and sent on a separate thread, one after another in the order they were requested.
    /// This method waits until Discord answered and throws the failure of an update. Inside an interaction controller
    /// method, defer the reply first. Guilds that aren't cached yet are updated by the next
    /// [CommandRegistry#updateGuildCommands()].
    ///
    /// @throws IllegalStateException if this session is closed, if [io.github.kaktushose.jdac.JDACommands] isn't
    ///                               started yet or if it is shut down
    void flush();

    /// Flushes the changes and closes this session. Like [#flush()], it waits until Discord answered and throws the
    /// failure of an update. Closing a closed session does nothing.
    ///
    /// @throws IllegalStateException if [io.github.kaktushose.jdac.JDACommands] isn't started yet or if it is shut down
    @Override
    void close();
}
