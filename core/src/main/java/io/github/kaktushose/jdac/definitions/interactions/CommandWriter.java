package io.github.kaktushose.jdac.definitions.interactions;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandSpec;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandTarget;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;

import java.util.Map;
import java.util.Set;

/// Registers and unregisters runtime commands. Implemented by the [CommandRegistry], which records the changes for
/// [io.github.kaktushose.jdac.JDACommands#updateGuildCommands()], and by the [CommandSession], which records them for
/// itself and sends them when it is flushed or closed.
@UnstableApi
public sealed interface CommandWriter permits CommandRegistry, CommandSession {

    /// Registers a slash command whose options are the parameters of the methods the [CommandSpec]s reference. All
    /// specs share one root name and form one command, the names can define sub commands and sub command groups.
    ///
    /// The command gets registered for the given guilds or as a global command if no guilds are given.
    ///
    /// @param guilds the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @param specs  the [CommandSpec]s of the command
    /// @throws IllegalArgumentException    if no [CommandSpec] is given
    /// @throws InvalidDeclarationException if a name breaks the rules of [CommandSpec], if the specs don't share one root
    ///                                     name, if a target isn't a dynamic slash command method or if Discord doesn't
    ///                                     accept the command
    /// @throws ConfigurationException      if a command defined in code uses the root name or if a runtime command with
    ///                                     the same root name is already registered for one of the guilds or in the
    ///                                     other [CommandScope], or if the command would exceed the
    ///                                     number of commands Discord allows per guild or globally
    void register(Set<Long> guilds, CommandSpec... specs);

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
    /// The command gets registered for the given guilds or as a global command if no guilds are given.
    ///
    /// @param guilds the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @param data   the [CommandData] of the command, without sub commands
    /// @param target the [CommandTarget] executing the command
    /// @throws InvalidDeclarationException if the command has sub commands, if the target isn't a dynamic command
    ///                                     method of the same command type or if the target of a slash command
    ///                                     declares options
    /// @throws ConfigurationException      if a command defined in code uses the name or if a runtime command with the
    ///                                     same name is already registered for one of the guilds or in the other
    ///                                     [CommandScope], or if the command would exceed the
    ///                                     number of commands Discord allows per guild or globally
    void register(Set<Long> guilds, CommandData data, CommandTarget target);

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
    /// The command gets registered for the given guilds or as a global command if no guilds are given.
    ///
    /// @param guilds  the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @param data    the [SlashCommandData] of the command
    /// @param targets the [CommandTarget]s by the full names of the sub commands, every sub command needs exactly
    ///                one
    /// @throws InvalidDeclarationException if the targets don't match the sub commands, if a target isn't a dynamic
    ///                                     slash command method or if it declares options
    /// @throws ConfigurationException      if a command defined in code uses the name or if a runtime command with the
    ///                                     same name is already registered for one of the guilds or in the other
    ///                                     [CommandScope], or if the command would exceed the
    ///                                     number of commands Discord allows per guild or globally
    void register(Set<Long> guilds, SlashCommandData data, Map<String, CommandTarget> targets);

    /// Unregisters every global runtime command with the given root name, including all its sub commands and the
    /// context commands of that name. Commands defined in code can't be unregistered.
    ///
    /// @param root the root name of the command
    /// @return `true` if a global runtime command with the given root name was registered
    boolean unregister(String root);

    /// Unregisters every runtime command with the given root name for the given guild, including all its sub commands
    /// and the context commands of that name. The command stays registered for its other guilds. Commands defined in
    /// code can't be unregistered.
    ///
    /// @param guild the id of the guild
    /// @param root  the root name of the command
    /// @return `true` if a runtime command with the given root name was registered for the guild
    boolean unregister(long guild, String root);
}
