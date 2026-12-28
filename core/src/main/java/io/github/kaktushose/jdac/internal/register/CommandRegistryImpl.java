package io.github.kaktushose.jdac.internal.register;

import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.definitions.interactions.AutoCompleteDefinition;
import io.github.kaktushose.jdac.definitions.interactions.CommandRegistry;
import io.github.kaktushose.jdac.definitions.interactions.CommandSession;
import io.github.kaktushose.jdac.definitions.interactions.InteractionDefinition;
import io.github.kaktushose.jdac.definitions.interactions.InteractionRegistry;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandEntry;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandSpec;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandTarget;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashCommandDefinition;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.internal.logging.JDACLogger;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// The [CommandRegistry] holding the commands defined in code and the runtime commands. [CommandSessionImpl]s write
/// to it with their own [CommandLog] and send their [Changes] through the updater set by
/// [JDACommands][io.github.kaktushose.jdac.JDACommands]. The registry's own [CommandLog] holds the guilds whose update
/// was postponed because they weren't cached.
public final class CommandRegistryImpl implements CommandRegistry {

    private static final Logger log = JDACLogger.getLogger(CommandRegistryImpl.class);
    private static final LocalizationFunction NO_LOCALIZATION = _ -> Map.of();
    private static final Pattern SPEC_NAME = Pattern.compile("[a-z0-9_-]+( [a-z0-9_-]+)*");
    private static final List<Command.Type> TYPES = List.of(Command.Type.SLASH, Command.Type.USER, Command.Type.MESSAGE);
    private final InteractionRegistry interactions;
    private final Map<Key, Registration> runtime = new ConcurrentHashMap<>();
    private volatile List<CommandEntry> global = List.of();
    private volatile List<CommandEntry> scoped = List.of();
    private final ReentrantLock lock = new ReentrantLock();
    private final CommandLog postponed = new CommandLog();
    private volatile @Nullable CommandUpdater updater;

    /// Constructs a new CommandRegistryImpl.
    ///
    /// @param interactions the [InteractionRegistry] holding the [CommandDefinition]s
    public CommandRegistryImpl(InteractionRegistry interactions) {
        this.interactions = interactions;
    }

    /// Adds every [CommandDefinition] of the [InteractionRegistry] that has a signature.
    public void index() {
        lock.lock();
        try {
            global = annotated(CommandScope.GLOBAL);
            scoped = annotated(CommandScope.GUILD);
        } finally {
            lock.unlock();
        }
    }

    /// Sets the [CommandUpdater] sending [Changes] to Discord.
    ///
    /// @param updater the [CommandUpdater] sending the [Changes]
    public void updater(CommandUpdater updater) {
        this.updater = updater;
    }

    @Override
    public CommandSession session() {
        return new CommandSessionImpl(this);
    }

    /// Removes the guilds whose update was postponed and returns them.
    ///
    /// @return the ids of the guilds whose update was postponed
    public Set<Long> takePostponedGuilds() {
        lock.lock();
        try {
            return postponed.takeGuilds();
        } finally {
            lock.unlock();
        }
    }

    /// Removes the given guilds from the postponed guilds, because they were updated.
    ///
    /// @param guilds the ids of the updated guilds
    public void updated(Collection<Long> guilds) {
        lock.lock();
        try {
            postponed.remove(guilds);
        } finally {
            lock.unlock();
        }
    }

    /// Records the given guilds as postponed, because their update couldn't be sent.
    ///
    /// @param guilds the ids of the guilds that weren't updated
    public void postpone(Collection<Long> guilds) {
        lock.lock();
        try {
            postponed.add(guilds);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void updateGlobalCommands() {
        CommandUpdater.complete(updater().updateGlobalCommands());
    }

    @Override
    public void updateGuildCommands() {
        CommandUpdater.complete(updater().updatePostponedGuildCommands());
    }

    @Override
    public void updateGuildCommands(Collection<Guild> guilds) {
        CommandUpdater.complete(updater().updateGuildCommands(Objects.requireNonNull(guilds)));
    }

    private CommandUpdater updater() {
        CommandUpdater current = updater;
        if (current == null) {
            throw new IllegalStateException("Commands can't be updated before JDACommands is started");
        }
        return current;
    }

    CompletableFuture<Void> flush(CommandLog changeLog) {
        CommandUpdater current = updater();
        Changes drained;
        lock.lock();
        try {
            drained = changeLog.drain();
        } finally {
            lock.unlock();
        }
        return drained.isEmpty() ? CompletableFuture.completedFuture(null) : current.update(drained);
    }

    private List<CommandEntry> annotated(CommandScope scope) {
        return interactions.find(CommandDefinition.class, definition ->
                        definition.signature() != null && definition.commandConfig().scope() == scope)
                .stream()
                .map(CommandEntry::of)
                .toList();
    }

    void register(CommandLog changeLog, @Nullable Set<Long> guilds, CommandSpec... specs) {
        lock.lock();
        try {
            if (specs.length == 0) {
                throw new IllegalArgumentException("At least one CommandSpec is required");
            }
            String root = specs[0].name().split(" ")[0];
            String description = null;
            List<CommandEntry> entries = new ArrayList<>();
            for (CommandSpec spec : specs) {
                if (!SPEC_NAME.matcher(spec.name()).matches()) {
                    throw new InvalidDeclarationException("command-spec-name", entry("name", spec.name()));
                }
                if (!spec.name().split(" ")[0].equals(root)) {
                    throw new InvalidDeclarationException("runtime-command-root", entry("name", root));
                }
                CommandTarget target = spec.target();
                if (target == null) {
                    if (description != null) {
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
        } finally {
            lock.unlock();
        }
    }

    void register(CommandLog changeLog, @Nullable Set<Long> guilds, CommandData data, CommandTarget target) {
        lock.lock();
        try {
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
        } finally {
            lock.unlock();
        }
    }

    void register(CommandLog changeLog, @Nullable Set<Long> guilds, SlashCommandData data, Map<String, CommandTarget> targets) {
        lock.lock();
        try {
            Map<String, String> leaves = leaves(data);
            if (!leaves.keySet().equals(targets.keySet())) {
                throw new InvalidDeclarationException("command-targets", entry("name", data.getName()),
                        entry("commands", leaves.keySet()), entry("targets", targets.keySet()));
            }
            List<CommandEntry> entries = new ArrayList<>();
            leaves.forEach((name, description) -> entries.add(
                    new CommandEntry(name, description, Command.Type.SLASH, dataTarget(targets.get(name), Command.Type.SLASH))));
            add(changeLog, data.getName(), Command.Type.SLASH, new Registration(List.copyOf(entries), copy(data), null), guilds);
        } finally {
            lock.unlock();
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
        String method = "%s#%s".formatted(target.origin().getName(), target.method());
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

    private void add(CommandLog changeLog, String root, Command.Type type, Registration registration, @Nullable Set<Long> guilds) {
        for (CommandEntry entry : registration.entries()) {
            annotated().filter(it -> clashes(it, entry)).findFirst().ifPresent(existing -> {
                throw duplicate(entry, existing);
            });
        }
        if (guilds != null && guilds.isEmpty()) {
            data(registration, NO_LOCALIZATION);
            log.debug("Runtime command {} registered for no guild", root);
            return;
        }
        Stream<Key> conflicting = guilds == null
                ? runtime.keySet().stream().filter(key -> key.root().equals(root) && key.type() == type)
                : Stream.concat(Stream.of(new Key(null, root, type)), guilds.stream().map(guild -> new Key(guild, root, type)))
                        .filter(runtime::containsKey);
        conflicting.findFirst().ifPresent(key -> {
            throw duplicate(registration.entries().getFirst(), runtime.get(key).entries().getFirst());
        });

        checkLimit(root, type, guilds);

        data(registration, NO_LOCALIZATION);
        if (guilds == null) {
            runtime.put(new Key(null, root, type), registration);
        } else {
            guilds.forEach(guild -> runtime.put(new Key(guild, root, type), registration));
        }
        changeLog.record(guilds);
        log.debug("Registered runtime command(s) {} for guild(s) {}",
                registration.entries().stream().map(CommandEntry::displayName).toList(),
                guilds == null ? "GLOBAL" : guilds);
    }

    private void checkLimit(String root, Command.Type type, @Nullable Set<Long> guilds) {
        int limit = switch (type) {
            case SLASH -> Commands.MAX_SLASH_COMMANDS;
            case USER -> Commands.MAX_USER_COMMANDS;
            case MESSAGE -> Commands.MAX_MESSAGE_COMMANDS;
            default -> Integer.MAX_VALUE;
        };
        if (guilds == null) {
            long annotatedRoots = global.stream().filter(entry -> entry.type() == type).map(CommandEntry::root).distinct().count();
            long runtimeRoots = runtime.keySet().stream().filter(key -> key.guild() == null && key.type() == type).count();
            if (annotatedRoots + runtimeRoots >= limit) {
                throw limitReached(root, type, "global", limit);
            }
            return;
        }
        Map<Long, Long> rootsByGuild = runtime.keySet().stream()
                .filter(key -> key.guild() != null && key.type() == type)
                .collect(Collectors.groupingBy(Key::guild, Collectors.counting()));
        for (long guild : guilds) {
            if (rootsByGuild.getOrDefault(guild, 0L) >= limit) {
                throw limitReached(root, type, "guild " + guild, limit);
            }
        }
    }

    private static ConfigurationException limitReached(String root, Command.Type type, String scope, int limit) {
        return new ConfigurationException("command-limit",
                entry("name", root), entry("type", type), entry("scope", scope), entry("limit", limit));
    }

    boolean unregister(CommandLog changeLog, @Nullable Long guild, String root) {
        lock.lock();
        try {
            boolean removed = false;
            for (Command.Type type : TYPES) {
                removed |= runtime.remove(new Key(guild, root, type)) != null;
            }
            if (removed) {
                changeLog.record(guild == null ? null : Set.of(guild));
            }
            return removed;
        } finally {
            lock.unlock();
        }
    }

    boolean unregisterEverywhere(CommandLog changeLog, String root) {
        lock.lock();
        try {
            List<Key> keys = runtime.keySet().stream().filter(key -> key.root().equals(root)).toList();
            keys.forEach(runtime::remove);
            if (keys.stream().anyMatch(key -> key.guild() == null)) {
                changeLog.record(null);
            }
            changeLog.add(keys.stream().map(Key::guild).filter(Objects::nonNull).collect(Collectors.toSet()));
            return !keys.isEmpty();
        } finally {
            lock.unlock();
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

    @Override
    public List<CommandEntry> entries() {
        Set<Registration> registrations = Collections.newSetFromMap(new IdentityHashMap<>());
        registrations.addAll(runtime.values());
        return Stream.concat(annotated(), registrations.stream().flatMap(it -> it.entries().stream())).toList();
    }

    @Override
    public boolean isTaken(@Nullable Long guild, String root) {
        return annotated().anyMatch(entry -> entry.root().equals(root))
                || TYPES.stream().anyMatch(type -> runtime.containsKey(new Key(null, root, type))
                || (guild != null && runtime.containsKey(new Key(guild, root, type))));
    }

    /// Gets the [CommandEntry]s of all commands defined in code with [CommandScope#GLOBAL].
    ///
    /// @return a [List] of [CommandEntry]s
    public List<CommandEntry> global() {
        return global;
    }

    /// Gets the [CommandEntry]s of all commands defined in code with [CommandScope#GUILD]. Their guilds are decided by
    /// the [io.github.kaktushose.jdac.scope.GuildScopeProvider].
    ///
    /// @return a [List] of [CommandEntry]s
    public List<CommandEntry> scoped() {
        return scoped;
    }

    /// Gets the [CommandData] of all global runtime commands.
    ///
    /// @param localizationFunction the [LocalizationFunction] to set
    /// @return a [List] of [CommandData]
    public List<CommandData> runtimeGlobal(LocalizationFunction localizationFunction) {
        return runtime.entrySet().stream()
                .filter(entry -> entry.getKey().guild() == null)
                .flatMap(entry -> data(entry.getValue(), localizationFunction).stream())
                .toList();
    }

    /// Gets the [CommandData] of the runtime guild commands of the given guilds.
    ///
    /// @param guilds               the ids of the guilds or `null` for every guild
    /// @param localizationFunction the [LocalizationFunction] to set
    /// @return a [Map] of guild ids and the [CommandData] of their commands
    public Map<Long, List<CommandData>> runtimeByGuild(@Nullable Set<Long> guilds, LocalizationFunction localizationFunction) {
        Map<Long, List<CommandData>> byGuild = new HashMap<>();
        Map<Registration, List<CommandData>> built = new IdentityHashMap<>();
        runtime.forEach((key, registration) -> {
            if (key.guild() != null && (guilds == null || guilds.contains(key.guild()))) {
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
        String description = registration.description();
        try {
            Collection<CommandData> data = CommandUpdater.commandData(registration.entries(), localizationFunction);
            for (CommandData command : data) {
                SlashCommandData slash = (SlashCommandData) command;
                if (description != null) {
                    slash.setDescription(description);
                }
                registration.entries().forEach(entry -> markAutoCompletes(slash, entry));
            }
            return List.copyOf(data);
        } catch (IllegalArgumentException e) {
            throw Helpers.jdaException(e, registration.entries().getFirst().definition());
        }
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
