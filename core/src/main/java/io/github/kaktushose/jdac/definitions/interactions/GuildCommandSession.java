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

/// A [CommandSession] bound to one guild. [#flush()] and [#close()] send one update for that guild to Discord if
/// its runtime commands changed. Like a [CommandSession], it records its changes for itself only and is meant to be
/// used by one thread.
///
/// ```java
/// try (GuildCommandSession session = jdaCommands.commands().session(guildId)) {
///     session.register(new CommandSpec("docs install", "How to install", target));
///     session.unregister("old");
/// }
/// ```
@UnstableApi
public final class GuildCommandSession implements AutoCloseable {

    private final CommandSession session;
    private final long guild;

    GuildCommandSession(CommandSession session, long guild) {
        this.session = session;
        this.guild = guild;
    }

    /// Gets the id of the guild this session is bound to.
    ///
    /// @return the id of the guild
    public long guild() {
        return guild;
    }

    /// Registers a slash command for the guild whose options are the parameters of the methods the [CommandSpec]s
    /// reference.
    ///
    /// @param specs the [CommandSpec]s of the command
    /// @throws IllegalArgumentException    if no [CommandSpec] is given
    /// @throws InvalidDeclarationException if the command isn't valid
    /// @throws ConfigurationException      if the root name is already used
    /// @throws IllegalStateException       if this session is closed
    /// @see CommandRegistry#register(Set, CommandSpec...)
    public void register(CommandSpec... specs) {
        session.register(Set.of(guild), specs);
    }

    /// Registers a command for the guild built as JDA [CommandData] and executed by the given method.
    ///
    /// @param data   the [CommandData] of the command, without sub commands
    /// @param target the [CommandTarget] executing the command
    /// @throws InvalidDeclarationException if the command isn't valid
    /// @throws ConfigurationException      if the name is already used
    /// @throws IllegalStateException       if this session is closed
    /// @see CommandRegistry#register(Set, CommandData, CommandTarget)
    public void register(CommandData data, CommandTarget target) {
        session.register(Set.of(guild), data, target);
    }

    /// Registers a slash command with sub commands for the guild built as JDA [SlashCommandData].
    ///
    /// @param data    the [SlashCommandData] of the command
    /// @param targets the [CommandTarget]s by the full names of the sub commands
    /// @throws InvalidDeclarationException if the command isn't valid
    /// @throws ConfigurationException      if the name is already used
    /// @throws IllegalStateException       if this session is closed
    /// @see CommandRegistry#register(Set, SlashCommandData, Map)
    public void register(SlashCommandData data, Map<String, CommandTarget> targets) {
        session.register(Set.of(guild), data, targets);
    }

    /// Unregisters every runtime command of the guild with the given root name.
    ///
    /// @param root the root name of the command
    /// @return `true` if a runtime command with the given root name was registered for the guild
    /// @throws IllegalStateException if this session is closed
    /// @see CommandRegistry#unregister(long, String)
    public boolean unregister(String root) {
        return session.unregister(guild, root);
    }

    /// Sends one update for the guild if its runtime commands changed through this session since the last flush. The
    /// session stays open.
    ///
    /// @throws IllegalStateException if this session is closed or if [io.github.kaktushose.jdac.JDACommands] isn't
    ///                               started yet
    public void flush() {
        session.flush();
    }

    /// Flushes the changes and closes this session. Closing a closed session does nothing.
    ///
    /// @throws IllegalStateException if [io.github.kaktushose.jdac.JDACommands] isn't started yet
    @Override
    public void close() {
        session.close();
    }
}
