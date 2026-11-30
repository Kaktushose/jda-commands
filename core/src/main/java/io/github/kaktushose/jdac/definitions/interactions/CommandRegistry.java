package io.github.kaktushose.jdac.definitions.interactions;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandEntry;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.internal.register.CommandUpdater;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// Maps the commands known to Discord to the [CommandDefinition]s executing them.
///
/// Commands defined in code are added at startup, their guilds are decided by the
/// [io.github.kaktushose.jdac.scope.GuildScopeProvider] at every update if their [CommandScope] is
/// [CommandScope#GUILD]. Commands registered at runtime are stored per guild and root name, global ones per root name.
/// A root name is either used by global commands or by guild commands, but never by both, and never by a command
/// defined in code and a command registered at runtime.
@UnstableApi
public final class CommandRegistry {

    private static final LocalizationFunction NO_LOCALIZATION = _ -> Map.of();
    private final InteractionRegistry interactions;
    private final Map<Key, List<CommandEntry>> runtime = new ConcurrentHashMap<>();
    private volatile List<CommandEntry> global = List.of();
    private volatile List<CommandEntry> scoped = List.of();

    /// Constructs a new CommandRegistry.
    ///
    /// @param interactions the [InteractionRegistry] holding the [CommandDefinition]s
    public CommandRegistry(InteractionRegistry interactions) {
        this.interactions = interactions;
    }

    /// Adds every [CommandDefinition] of the [InteractionRegistry] that has a signature.
    @ApiStatus.Internal
    public synchronized void index() {
        global = annotated(CommandScope.GLOBAL);
        scoped = annotated(CommandScope.GUILD);
    }

    private List<CommandEntry> annotated(CommandScope scope) {
        return interactions.find(CommandDefinition.class, definition ->
                        definition.signature() != null && definition.commandConfig().scope() == scope)
                .stream()
                .map(CommandEntry::of)
                .toList();
    }

    private Stream<CommandEntry> annotated() {
        return Stream.concat(global.stream(), scoped.stream());
    }

    /// Adds the given [CommandEntry]s as a runtime command for the given guilds or globally if no guilds are given.
    ///
    /// @param name    the root name of the command
    /// @param entries the [CommandEntry]s of the command
    /// @param guilds  the ids of the guilds or an empty [Set] for a global command
    /// @throws InvalidDeclarationException if a slash command doesn't use the name as root name or if Discord doesn't
    ///                                     accept the commands
    /// @throws ConfigurationException      if a command defined in code with the same name exists or if a runtime
    ///                                     command with the same name is already registered for one of the guilds or
    ///                                     in the other [CommandScope]
    @ApiStatus.Internal
    public synchronized void add(String name, List<CommandEntry> entries, Set<Long> guilds) {
        for (CommandEntry entry : entries) {
            if (entry.type() == Command.Type.SLASH && !entry.root().equals(name)) {
                throw new InvalidDeclarationException("runtime-command-root", entry("name", name));
            }
            annotated().filter(it -> clashes(it, entry)).findFirst().ifPresent(existing -> {
                throw duplicate(entry, existing);
            });
        }
        runtime.forEach((key, registered) -> {
            if (key.guild() == null || guilds.isEmpty() || guilds.contains(key.guild())) {
                registered.stream()
                        .filter(existing -> key.root().equals(name) || entries.stream().anyMatch(it -> clashes(existing, it)))
                        .findFirst()
                        .ifPresent(existing -> {
                            throw duplicate(entries.getFirst(), existing);
                        });
            }
        });

        CommandUpdater.commandData(entries, NO_LOCALIZATION);
        List<CommandEntry> stored = List.copyOf(entries);
        if (guilds.isEmpty()) {
            runtime.put(new Key(null, name), stored);
        }
        guilds.forEach(guild -> runtime.put(new Key(guild, name), stored));
    }

    /// Removes a runtime command.
    ///
    /// @param guild the id of the guild or `null` for a global command
    /// @param name  the root name of the command
    /// @return `true` if the command was registered
    @ApiStatus.Internal
    public synchronized boolean remove(@Nullable Long guild, String name) {
        return runtime.remove(new Key(guild, name)) != null;
    }

    /// Attempts to find the [CommandEntry] of an invoked command. Runtime commands of the guild take precedence over
    /// global runtime commands, which take precedence over commands defined in code.
    ///
    /// @param guild the id of the guild the command was invoked in or `null` if it wasn't invoked in a guild
    /// @param type  the [Command.Type] of the command
    /// @param name  the full name of the command
    /// @return an [Optional] holding the [CommandEntry] or an empty [Optional] if no command was found
    public Optional<CommandEntry> find(@Nullable Long guild, Command.Type type, String name) {
        Predicate<CommandEntry> matches = entry -> entry.type() == type && entry.name().equals(name);
        Optional<CommandEntry> found = guild == null ? Optional.empty() : runtime(guild).filter(matches).findFirst();
        return found
                .or(() -> runtime(null).filter(matches).findFirst())
                .or(() -> annotated().filter(matches).findFirst());
    }

    /// Gets the [CommandEntry]s of all commands, the ones defined in code and the ones registered at runtime for any
    /// guild or globally. A runtime command registered for several guilds in one registration is contained once.
    ///
    /// @return an unmodifiable [List] of [CommandEntry]s
    public List<CommandEntry> entries() {
        Set<List<CommandEntry>> registrations = Collections.newSetFromMap(new IdentityHashMap<>());
        registrations.addAll(runtime.values());
        return Stream.concat(annotated(), registrations.stream().flatMap(Collection::stream)).toList();
    }

    /// Whether a root name is used by a command defined in code, by a global runtime command or by a runtime command of
    /// the given guild.
    ///
    /// @param guild the id of the guild or `null` to only check commands defined in code and global runtime commands
    /// @param root  the root name
    /// @return `true` if the root name is used
    public boolean isTaken(@Nullable Long guild, String root) {
        return annotated().anyMatch(entry -> entry.root().equals(root))
                || runtime.keySet().stream().anyMatch(key -> key.root().equals(root)
                && (key.guild() == null || Objects.equals(key.guild(), guild)));
    }

    /// Gets the [CommandEntry]s of all global commands, the ones defined in code with [CommandScope#GLOBAL] and the
    /// global runtime commands.
    ///
    /// @return a [List] of [CommandEntry]s
    @ApiStatus.Internal
    public List<CommandEntry> global() {
        return Stream.concat(global.stream(), runtime(null)).toList();
    }

    /// Gets the [CommandEntry]s of all commands defined in code with [CommandScope#GUILD]. Their guilds are decided by
    /// the [io.github.kaktushose.jdac.scope.GuildScopeProvider].
    ///
    /// @return a [List] of [CommandEntry]s
    @ApiStatus.Internal
    public List<CommandEntry> scoped() {
        return scoped;
    }

    /// Gets the [CommandEntry]s of all runtime guild commands.
    ///
    /// @return a [Map] of guild ids and the [CommandEntry]s of their commands
    @ApiStatus.Internal
    public Map<Long, List<CommandEntry>> byGuild() {
        Map<Long, List<CommandEntry>> byGuild = new HashMap<>();
        runtime.forEach((key, entries) -> {
            if (key.guild() != null) {
                byGuild.computeIfAbsent(key.guild(), _ -> new ArrayList<>()).addAll(entries);
            }
        });
        return byGuild;
    }

    private Stream<CommandEntry> runtime(@Nullable Long guild) {
        return runtime.entrySet().stream()
                .filter(entry -> Objects.equals(entry.getKey().guild(), guild))
                .flatMap(entry -> entry.getValue().stream());
    }

    private static boolean clashes(CommandEntry command, CommandEntry other) {
        if (command.type() != other.type()) {
            return false;
        }
        return command.type() == Command.Type.SLASH
                ? command.root().equals(other.root())
                : command.name().equals(other.name());
    }

    private static ConfigurationException duplicate(CommandEntry command, CommandEntry duplicate) {
        return new ConfigurationException(
                "duplicate-commands",
                entry("display", command.displayName()),
                entry("command", methodName(command)),
                entry("duplicate", methodName(duplicate))
        );
    }

    private static String methodName(CommandEntry entry) {
        return Helpers.methodName(entry.definition().classDescription(), entry.definition().methodDescription());
    }

    private record Key(@Nullable Long guild, String root) { }
}
