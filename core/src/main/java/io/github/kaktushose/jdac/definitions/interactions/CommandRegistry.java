package io.github.kaktushose.jdac.definitions.interactions;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandEntry;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandSpec;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandTarget;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashCommandDefinition;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.internal.logging.JDACLogger;
import io.github.kaktushose.jdac.internal.register.CommandUpdater;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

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
/// This class is thread safe.
@UnstableApi
public final class CommandRegistry {

    private static final Logger log = JDACLogger.getLogger(CommandRegistry.class);
    private static final LocalizationFunction NO_LOCALIZATION = _ -> Map.of();
    private static final List<Command.Type> TYPES = List.of(Command.Type.SLASH, Command.Type.USER, Command.Type.MESSAGE);
    private final InteractionRegistry interactions;
    private final Map<Key, Registration> runtime = new ConcurrentHashMap<>();
    private volatile List<CommandEntry> global = List.of();
    private volatile List<CommandEntry> scoped = List.of();
    private final Object lock = new Object();
    private final CommandLog changes = new CommandLog();
    private volatile @Nullable Consumer<Changes> updater;

    /// Constructs a new CommandRegistry.
    ///
    /// @param interactions the [InteractionRegistry] holding the [CommandDefinition]s
    public CommandRegistry(InteractionRegistry interactions) {
        this.interactions = interactions;
    }

    /// Adds every [CommandDefinition] of the [InteractionRegistry] that has a signature.
    @ApiStatus.Internal
    public void index() {
        synchronized (lock) {
            global = annotated(CommandScope.GLOBAL);
            scoped = annotated(CommandScope.GUILD);
        }
    }

    /// Sets the action sending [Changes] to Discord.
    ///
    /// @param updater the action sending the [Changes]
    @ApiStatus.Internal
    public void updater(Consumer<Changes> updater) {
        this.updater = updater;
    }

    /// Opens a [CommandSession] that records its own changes and sends them to Discord when it is flushed or closed.
    ///
    /// @return a new [CommandSession]
    public CommandSession session() {
        return new CommandSession(this);
    }

    /// Opens a [GuildCommandSession] bound to the given guild that records its own changes and sends them to Discord
    /// when it is flushed or closed.
    ///
    /// @param guild the id of the guild
    /// @return a new [GuildCommandSession]
    public GuildCommandSession session(long guild) {
        return new GuildCommandSession(session(), guild);
    }

    /// Removes the changed guilds from the changes recorded by this registry and returns them.
    ///
    /// @return the ids of the guilds whose runtime commands changed since the last update
    @ApiStatus.Internal
    public Set<Long> takeChangedGuilds() {
        synchronized (lock) {
            return changes.takeGuilds();
        }
    }

    /// Removes the given guilds from the changes recorded by this registry.
    ///
    /// @param guilds the ids of the updated guilds
    @ApiStatus.Internal
    public void updated(Collection<Long> guilds) {
        synchronized (lock) {
            changes.remove(guilds);
        }
    }

    /// Records the given guilds as changed again, because their update couldn't be sent.
    ///
    /// @param guilds the ids of the guilds that weren't updated
    @ApiStatus.Internal
    public void notUpdated(Collection<Long> guilds) {
        synchronized (lock) {
            changes.add(guilds);
        }
    }

    /// Removes the global commands from the changes recorded by this registry.
    @ApiStatus.Internal
    public void updatedGlobal() {
        synchronized (lock) {
            changes.takeGlobal();
        }
    }

    void flush(CommandLog changeLog) {
        Consumer<Changes> current = updater;
        if (current == null) {
            throw new IllegalStateException("Commands can't be updated before JDACommands is started");
        }
        Changes drained;
        synchronized (lock) {
            drained = changeLog.drain();
        }
        if (!drained.isEmpty()) {
            current.accept(drained);
        }
    }

    private List<CommandEntry> annotated(CommandScope scope) {
        return interactions.find(CommandDefinition.class, definition ->
                        definition.signature() != null && definition.commandConfig().scope() == scope)
                .stream()
                .map(CommandEntry::of)
                .toList();
    }

    /// Registers a slash command whose options are the parameters of the methods the [CommandSpec]s reference. All
    /// specs share one root name and form one command, the names can define sub commands and sub command groups.
    ///
    /// The command gets registered for the given guilds or as a global command if no guilds are given.
    ///
    /// @param guilds the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @param specs  the [CommandSpec]s of the command
    /// @throws IllegalArgumentException    if no [CommandSpec] is given
    /// @throws InvalidDeclarationException if the specs don't share one root name, if a target isn't a dynamic slash
    ///                                     command method or if Discord doesn't accept the command
    /// @throws ConfigurationException      if a command defined in code uses the root name or if a runtime command with
    ///                                     the same root name is already registered for one of the guilds or in the
    ///                                     other [CommandScope]
    public void register(Set<Long> guilds, CommandSpec... specs) {
        register(changes, guilds, specs);
    }

    void register(CommandLog changeLog, Set<Long> guilds, CommandSpec... specs) {
        synchronized (lock) {
            if (specs.length == 0) {
                throw new IllegalArgumentException("At least one CommandSpec is required");
            }
            String root = specs[0].name().split(" ")[0];
            String description = null;
            List<CommandEntry> entries = new ArrayList<>();
            for (CommandSpec spec : specs) {
                if (!spec.name().split(" ")[0].equals(root)) {
                    throw new InvalidDeclarationException("runtime-command-root", entry("name", root));
                }
                CommandTarget target = spec.target();
                if (target == null) {
                    if (!spec.name().equals(root) || description != null) {
                        throw new InvalidDeclarationException("command-spec-root", entry("name", root));
                    }
                    description = spec.description();
                    continue;
                }
                CommandDefinition definition = target(target, Command.Type.SLASH);
                Helpers.checkCommandName(spec.name(), methodName(definition));
                entries.add(new CommandEntry(spec.name(), spec.description(), Command.Type.SLASH, definition));
            }
            if (entries.isEmpty() || (description != null && entries.stream().noneMatch(it -> it.name().contains(" ")))) {
                throw new InvalidDeclarationException("command-spec-root", entry("name", root));
            }
            add(changeLog, root, Command.Type.SLASH, new Registration(List.copyOf(entries), null, description), guilds);
        }
    }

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
    ///                                     [CommandScope]
    public void register(Set<Long> guilds, CommandData data, CommandTarget target) {
        register(changes, guilds, data, target);
    }

    void register(CommandLog changeLog, Set<Long> guilds, CommandData data, CommandTarget target) {
        synchronized (lock) {
            String description = "";
            if (data instanceof SlashCommandData slash) {
                if (!slash.getSubcommands().isEmpty() || !slash.getSubcommandGroups().isEmpty()) {
                    throw new InvalidDeclarationException("command-data-subcommands", entry("name", data.getName()));
                }
                description = slash.getDescription();
            }
            CommandDefinition definition = dataTarget(target, data.getType());
            CommandEntry entry = new CommandEntry(data.getName(), description, data.getType(), definition);
            add(changeLog, entry.root(), data.getType(), new Registration(List.of(entry), copy(data), null), guilds);
        }
    }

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
    ///                                     [CommandScope]
    public void register(Set<Long> guilds, SlashCommandData data, Map<String, CommandTarget> targets) {
        register(changes, guilds, data, targets);
    }

    void register(CommandLog changeLog, Set<Long> guilds, SlashCommandData data, Map<String, CommandTarget> targets) {
        synchronized (lock) {
            Map<String, String> leaves = leaves(data);
            if (!leaves.keySet().equals(targets.keySet())) {
                throw new InvalidDeclarationException("command-targets", entry("name", data.getName()),
                        entry("commands", leaves.keySet()), entry("targets", targets.keySet()));
            }
            List<CommandEntry> entries = new ArrayList<>();
            leaves.forEach((name, description) -> entries.add(
                    new CommandEntry(name, description, Command.Type.SLASH, dataTarget(targets.get(name), Command.Type.SLASH))));
            add(changeLog, data.getName(), Command.Type.SLASH, new Registration(List.copyOf(entries), copy(data), null), guilds);
        }
    }

    private static Map<String, String> leaves(SlashCommandData data) {
        Map<String, String> leaves = new LinkedHashMap<>();
        if (data.getSubcommands().isEmpty() && data.getSubcommandGroups().isEmpty()) {
            leaves.put(data.getName(), data.getDescription());
        }
        for (SubcommandData sub : data.getSubcommands()) {
            leaves.put(String.join(" ", data.getName(), sub.getName()), sub.getDescription());
        }
        data.getSubcommandGroups().forEach(group -> group.getSubcommands().forEach(sub ->
                leaves.put(String.join(" ", data.getName(), group.getName(), sub.getName()), sub.getDescription())));
        return leaves;
    }

    private CommandDefinition dataTarget(CommandTarget target, Command.Type type) {
        CommandDefinition definition = target(target, type);
        if (definition instanceof SlashCommandDefinition slash && !slash.commandOptions().isEmpty()) {
            throw new InvalidDeclarationException("command-target-options", entry("method", methodName(definition)));
        }
        return definition;
    }

    private CommandDefinition target(CommandTarget target, Command.Type type) {
        String method = "%s.%s".formatted(target.origin().getName(), target.method());
        String id = InteractionDefinition.createDefinitionId(target.origin().getName(), target.method());
        CommandDefinition definition = interactions.find(CommandDefinition.class, it -> it.definitionId().equals(id))
                .stream()
                .findFirst()
                .orElseThrow(() -> new InvalidDeclarationException("command-target", entry("method", method)));
        if (definition.signature() != null) {
            throw new InvalidDeclarationException("command-target", entry("method", method));
        }
        if (definition.commandType() != type) {
            throw new InvalidDeclarationException("command-target-type",
                    entry("method", method), entry("expected", definition.commandType()), entry("actual", type));
        }
        return definition;
    }

    private void add(CommandLog changeLog, String root, Command.Type type, Registration registration, Set<Long> guilds) {
        for (CommandEntry entry : registration.entries()) {
            annotated().filter(it -> clashes(it, entry)).findFirst().ifPresent(existing -> {
                throw duplicate(entry, existing);
            });
        }
        Stream<Key> conflicting = guilds.isEmpty()
                ? runtime.keySet().stream().filter(key -> key.root().equals(root) && key.type() == type)
                : Stream.concat(Stream.of(new Key(null, root, type)), guilds.stream().map(guild -> new Key(guild, root, type)))
                        .filter(runtime::containsKey);
        conflicting.findFirst().ifPresent(key -> {
            throw duplicate(registration.entries().getFirst(), runtime.get(key).entries().getFirst());
        });

        data(registration, NO_LOCALIZATION);
        if (guilds.isEmpty()) {
            runtime.put(new Key(null, root, type), registration);
        }
        guilds.forEach(guild -> runtime.put(new Key(guild, root, type), registration));
        changeLog.record(guilds);
        log.debug("Registered runtime command(s) {} for guild(s) {}",
                registration.entries().stream().map(CommandEntry::displayName).toList(),
                guilds.isEmpty() ? "GLOBAL" : guilds);
    }

    /// Unregisters every global runtime command with the given root name, including all its sub commands and the
    /// context commands of that name. Commands defined in code can't be unregistered.
    ///
    /// @param root the root name of the command
    /// @return `true` if a global runtime command with the given root name was registered
    public boolean unregister(String root) {
        return unregister(changes, null, root);
    }

    /// Unregisters every runtime command with the given root name for the given guild, including all its sub commands
    /// and the context commands of that name. The command stays registered for its other guilds. Commands defined in
    /// code can't be unregistered.
    ///
    /// @param guild the id of the guild
    /// @param root  the root name of the command
    /// @return `true` if a runtime command with the given root name was registered for the guild
    public boolean unregister(long guild, String root) {
        return unregister(changes, guild, root);
    }

    boolean unregister(CommandLog changeLog, @Nullable Long guild, String root) {
        synchronized (lock) {
            boolean removed = false;
            for (Command.Type type : TYPES) {
                removed |= runtime.remove(new Key(guild, root, type)) != null;
            }
            if (removed) {
                changeLog.record(guild == null ? Set.of() : Set.of(guild));
            }
            return removed;
        }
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
        String root = type == Command.Type.SLASH ? name.split(" ")[0] : name;
        Optional<CommandEntry> found = guild == null ? Optional.empty() : runtime(new Key(guild, root, type), matches);
        return found
                .or(() -> runtime(new Key(null, root, type), matches))
                .or(() -> annotated().filter(matches).findFirst());
    }

    private Optional<CommandEntry> runtime(Key key, Predicate<CommandEntry> matches) {
        Registration registration = runtime.get(key);
        return registration == null ? Optional.empty() : registration.entries().stream().filter(matches).findFirst();
    }

    /// Gets the [CommandEntry]s of all commands, the ones defined in code and the ones registered at runtime for any
    /// guild or globally. A runtime command registered for several guilds in one registration is contained once.
    ///
    /// @return an unmodifiable [List] of [CommandEntry]s
    public List<CommandEntry> entries() {
        Set<Registration> registrations = Collections.newSetFromMap(new IdentityHashMap<>());
        registrations.addAll(runtime.values());
        return Stream.concat(annotated(), registrations.stream().flatMap(it -> it.entries().stream())).toList();
    }

    /// Whether a root name is used by a command defined in code, by a global runtime command or by a runtime command of
    /// the given guild.
    ///
    /// @param guild the id of the guild or `null` to only check commands defined in code and global runtime commands
    /// @param root  the root name
    /// @return `true` if the root name is used
    public boolean isTaken(@Nullable Long guild, String root) {
        return annotated().anyMatch(entry -> entry.root().equals(root))
                || TYPES.stream().anyMatch(type -> runtime.containsKey(new Key(null, root, type))
                || (guild != null && runtime.containsKey(new Key(guild, root, type))));
    }

    /// Gets the [CommandEntry]s of all commands defined in code with [CommandScope#GLOBAL].
    ///
    /// @return a [List] of [CommandEntry]s
    @ApiStatus.Internal
    public List<CommandEntry> global() {
        return global;
    }

    /// Gets the [CommandEntry]s of all commands defined in code with [CommandScope#GUILD]. Their guilds are decided by
    /// the [io.github.kaktushose.jdac.scope.GuildScopeProvider].
    ///
    /// @return a [List] of [CommandEntry]s
    @ApiStatus.Internal
    public List<CommandEntry> scoped() {
        return scoped;
    }

    /// Gets the [CommandData] of all global runtime commands.
    ///
    /// @param localizationFunction the [LocalizationFunction] to set
    /// @return a [List] of [CommandData]
    @ApiStatus.Internal
    public List<CommandData> runtimeGlobal(LocalizationFunction localizationFunction) {
        return runtime.entrySet().stream()
                .filter(entry -> entry.getKey().guild() == null)
                .flatMap(entry -> data(entry.getValue(), localizationFunction).stream())
                .toList();
    }

    /// Gets the [CommandData] of all runtime guild commands.
    ///
    /// @param localizationFunction the [LocalizationFunction] to set
    /// @return a [Map] of guild ids and the [CommandData] of their commands
    @ApiStatus.Internal
    public Map<Long, List<CommandData>> runtimeByGuild(LocalizationFunction localizationFunction) {
        Map<Long, List<CommandData>> byGuild = new HashMap<>();
        Map<Registration, List<CommandData>> built = new IdentityHashMap<>();
        runtime.forEach((key, registration) -> {
            if (key.guild() != null) {
                byGuild.computeIfAbsent(key.guild(), _ -> new ArrayList<>())
                        .addAll(built.computeIfAbsent(registration, it -> data(it, localizationFunction)));
            }
        });
        return byGuild;
    }

    private List<CommandData> data(Registration registration, LocalizationFunction localizationFunction) {
        if (registration.data() != null) {
            CommandData data = copy(registration.data());
            data.setLocalizationFunction(localizationFunction);
            return List.of(data);
        }
        Collection<CommandData> data = CommandUpdater.commandData(registration.entries(), localizationFunction);
        String description = registration.description();
        try {
            for (CommandData command : data) {
                SlashCommandData slash = (SlashCommandData) command;
                if (description != null) {
                    slash.setDescription(description);
                }
                registration.entries().forEach(entry -> markAutoCompletes(slash, entry));
            }
        } catch (IllegalArgumentException e) {
            throw Helpers.jdaException(e, registration.entries().getFirst().definition());
        }
        return List.copyOf(data);
    }

    private void markAutoCompletes(SlashCommandData data, CommandEntry entry) {
        Collection<AutoCompleteDefinition> autoCompletes = interactions.find(AutoCompleteDefinition.class, _ -> true);
        options(data, entry.name()).stream()
                .filter(option -> option.getType().canSupportChoices() && !option.isAutoComplete() && option.getChoices().isEmpty())
                .filter(option -> Helpers.findAutoComplete(autoCompletes, entry.name(),
                        entry.definition().methodDescription().name(), option.getName(), entry.displayName()) != null)
                .forEach(option -> option.setAutoComplete(true));
    }

    private static List<OptionData> options(SlashCommandData data, String name) {
        String[] labels = name.split(" ");
        return switch (labels.length) {
            case 1 -> data.getOptions();
            case 2 -> data.getSubcommands().stream()
                    .filter(sub -> sub.getName().equals(labels[1]))
                    .findFirst()
                    .map(SubcommandData::getOptions)
                    .orElse(List.of());
            default -> data.getSubcommandGroups().stream()
                    .filter(group -> group.getName().equals(labels[1]))
                    .flatMap(group -> group.getSubcommands().stream())
                    .filter(sub -> sub.getName().equals(labels[2]))
                    .findFirst()
                    .map(SubcommandData::getOptions)
                    .orElse(List.of());
        };
    }

    private static CommandData copy(CommandData data) {
        return CommandData.fromData(data.toData());
    }

    private Stream<CommandEntry> annotated() {
        return Stream.concat(global.stream(), scoped.stream());
    }

    private static boolean clashes(CommandEntry command, CommandEntry other) {
        return command.type() == other.type() && command.root().equals(other.root());
    }

    private static ConfigurationException duplicate(CommandEntry command, CommandEntry duplicate) {
        return new ConfigurationException(
                "duplicate-commands",
                entry("display", command.displayName()),
                entry("command", methodName(command.definition())),
                entry("duplicate", methodName(duplicate.definition()))
        );
    }

    private static String methodName(CommandDefinition definition) {
        return Helpers.methodName(definition.classDescription(), definition.methodDescription());
    }

    private record Key(@Nullable Long guild, String root, Command.Type type) { }

    /// The changes to send to Discord.
    ///
    /// @param global whether the global commands changed
    /// @param guilds the ids of the guilds whose commands changed
    @ApiStatus.Internal
    public record Changes(boolean global, Set<Long> guilds) {

        /// Whether nothing changed.
        ///
        /// @return `true` if neither the global commands nor the commands of a guild changed
        public boolean isEmpty() {
            return !global && guilds.isEmpty();
        }
    }

    private record Registration(List<CommandEntry> entries, @Nullable CommandData data, @Nullable String description) { }
}
