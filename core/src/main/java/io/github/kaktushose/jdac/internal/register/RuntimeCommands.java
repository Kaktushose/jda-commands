package io.github.kaktushose.jdac.internal.register;

import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction;
import io.github.kaktushose.jdac.definitions.interactions.InteractionDefinition;
import io.github.kaktushose.jdac.definitions.interactions.InteractionRegistry;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition.CommandConfig;
import io.github.kaktushose.jdac.definitions.interactions.command.ContextCommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashCommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashSignature;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// Builds and stores the [CommandDefinition]s of all registered runtime commands.
///
/// The definitions of a runtime command are stored per guild and name, global commands per name. The slash commands
/// of a runtime command share its name as root name. A name can either be used by global commands or by guild
/// commands, but never by both. Runtime commands aren't stored in the [InteractionRegistry], because the same name
/// can be used by multiple guilds.
@ApiStatus.Internal
public final class RuntimeCommands {
    private static final LocalizationFunction NO_LOCALIZATION = _ -> Map.of();
    private final Map<Key, List<CommandDefinition>> commands = new ConcurrentHashMap<>();
    private final Set<Class<?>> indexedControllers = ConcurrentHashMap.newKeySet();
    private final InteractionRegistry registry;

    /// Constructs a new RuntimeCommands.
    ///
    /// @param registry the [InteractionRegistry] holding the annotated commands
    public RuntimeCommands(InteractionRegistry registry) {
        this.registry = registry;
    }

    /// Builds the [CommandDefinition]s of a runtime command from the methods of the given controller that are
    /// annotated with [`@Command`][io.github.kaktushose.jdac.annotations.interactions.Command]. The methods are built like annotated commands, the given name is used like the value
    /// of [`@Interaction`][io.github.kaktushose.jdac.annotations.interactions.Interaction]. The components and modals of
    /// the controller get registered once, when the controller is used for the first time.
    ///
    /// @param controller   the controller class
    /// @param name         the name of the command
    /// @param description  the description of the slash command method without a sub command name or a blank [String]
    ///                     to use the one of the annotation
    /// @param globalConfig the global [CommandConfig]
    /// @return the [CommandDefinition]s
    /// @throws InvalidDeclarationException if the controller isn't annotated with [RuntimeInteraction], doesn't define a
    ///                                     command or if a method is declared incorrectly
    public synchronized List<CommandDefinition> definitions(Class<?> controller, String name, String description, CommandConfig globalConfig) {
        var clazz = registry.descriptor().describe(controller);
        var built = clazz.hasAnnotation(RuntimeInteraction.class)
                ? registry.build(clazz, globalConfig)
                : List.<InteractionDefinition>of();
        List<CommandDefinition> commands = built.stream()
                .filter(CommandDefinition.class::isInstance)
                .map(CommandDefinition.class::cast)
                .map(command -> command instanceof SlashCommandDefinition slash
                        ? slash(slash, name, description)
                        : command)
                .toList();
        if (commands.isEmpty()) {
            throw new InvalidDeclarationException("runtime-command-method", entry("class", clazz.name()));
        }
        if (indexedControllers.add(controller)) {
            built.stream().filter(it -> !(it instanceof CommandDefinition)).forEach(registry.definitions()::add);
        }
        return commands;
    }

    /// Registers the components and modals of the given handler class of a
    /// [io.github.kaktushose.jdac.definitions.interactions.command.RuntimeCommand] or a
    /// [io.github.kaktushose.jdac.definitions.interactions.command.RuntimeContextCommand], once, when the class is
    /// used for the first time.
    ///
    /// @param handler      the handler class
    /// @param globalConfig the global [CommandConfig]
    /// @throws InvalidDeclarationException if a component or modal method is declared incorrectly
    public synchronized void components(Class<?> handler, CommandConfig globalConfig) {
        if (indexedControllers.contains(handler)) {
            return;
        }
        registry.build(registry.descriptor().describe(handler), globalConfig).stream()
                .filter(it -> !(it instanceof CommandDefinition))
                .forEach(registry.definitions()::add);
        indexedControllers.add(handler);
    }

    private static SlashCommandDefinition slash(SlashCommandDefinition built, String name, String description) {
        return new SlashCommandDefinition(
                built.classDescription(),
                built.methodDescription(),
                built.permissions(),
                built.commandConfig(),
                new SlashSignature(
                        String.join(" ", name, name(built)).trim(),
                        name(built).isEmpty() && !description.isBlank() ? description : Objects.requireNonNull(built.signature()).description()
                ),
                built.commandOptions()
        );
    }

    /// Adds the [CommandDefinition]s of a runtime command for the given guilds or globally if no guilds are given. The
    /// [CommandScope] of the definitions is set accordingly.
    ///
    /// @param name        the name of the command, which is the root name of its slash commands
    /// @param definitions the [CommandDefinition]s of the command
    /// @param guilds      the ids of the guilds or an empty [Set] for a global command
    /// @throws InvalidDeclarationException if a slash command doesn't use the name as root name or if Discord doesn't
    ///                                     accept the commands
    /// @throws ConfigurationException      if no type adapter exists for one of the option types, if an annotated
    ///                                     command with the same name exists or if a runtime command with the same
    ///                                     name is already registered for one of the guilds or in the other
    ///                                     [CommandScope]
    public synchronized void add(String name, List<? extends CommandDefinition> definitions, Set<Long> guilds) {
        for (var definition : definitions) {
            if (definition instanceof SlashCommandDefinition && !root(name(definition)).equals(name)) {
                throw new InvalidDeclarationException("runtime-command-root", entry("name", name));
            }
            registry.find(CommandDefinition.class, it -> clashes(it, definition)).stream()
                    .findFirst()
                    .ifPresent(annotated -> {
                        throw duplicate(definition, annotated);
                    });
        }
        commands.forEach((key, registered) -> {
            if (key.guild() == null || guilds.isEmpty() || guilds.contains(key.guild())) {
                registered.stream()
                        .filter(existing -> key.name().equals(name) || definitions.stream().anyMatch(it -> clashes(existing, it)))
                        .findFirst()
                        .ifPresent(existing -> {
                            throw duplicate(definitions.getFirst(), existing);
                        });
            }
        });

        List<CommandDefinition> scoped = definitions.stream().map(definition -> scoped(definition, guilds.isEmpty())).toList();
        data(scoped, NO_LOCALIZATION);
        if (guilds.isEmpty()) {
            commands.put(new Key(null, name), scoped);
        }
        guilds.forEach(guild -> commands.put(new Key(guild, name), scoped));
    }

    private static boolean clashes(CommandDefinition command, CommandDefinition other) {
        return switch (command) {
            case SlashCommandDefinition slash when other instanceof SlashCommandDefinition ->
                    root(name(slash)).equals(root(name(other)));
            case ContextCommandDefinition context when other instanceof ContextCommandDefinition ->
                    name(context).equals(name(other)) && context.commandType() == other.commandType();
            default -> false;
        };
    }

    private static CommandDefinition scoped(CommandDefinition definition, boolean global) {
        var config = definition.commandConfig();
        var scopedConfig = new CommandConfig(
                config.context(),
                config.integration(),
                global ? CommandScope.GLOBAL : CommandScope.GUILD,
                config.isNSFW(),
                config.enabledPermissions()
        );
        return switch (definition) {
            case SlashCommandDefinition slash -> new SlashCommandDefinition(
                    slash.classDescription(),
                    slash.methodDescription(),
                    slash.permissions(),
                    scopedConfig,
                    slash.signature(),
                    slash.commandOptions()
            );
            case ContextCommandDefinition context -> new ContextCommandDefinition(
                    context.classDescription(),
                    context.methodDescription(),
                    context.permissions(),
                    context.signature(),
                    context.commandType(),
                    scopedConfig
            );
        };
    }

    private static ConfigurationException duplicate(CommandDefinition command, CommandDefinition duplicate) {
        return new ConfigurationException(
                "duplicate-commands",
                entry("display", command.displayName()),
                entry("command", "%s.%s".formatted(command.classDescription().name(), command.methodDescription().name())),
                entry("duplicate", "%s.%s".formatted(duplicate.classDescription().name(), duplicate.methodDescription().name()))
        );
    }

    private static String name(CommandDefinition definition) {
        return Objects.requireNonNull(definition.signature()).name();
    }

    private static String root(String name) {
        return name.split(" ")[0];
    }

    /// Removes a runtime command.
    ///
    /// @param guild the id of the guild or `null` for a global command
    /// @param name  the name of the command
    /// @return `true` if the command was registered
    public synchronized boolean remove(@Nullable Long guild, String name) {
        return commands.remove(new Key(guild, name)) != null;
    }

    /// Attempts to find a [CommandDefinition] of a runtime command. Guild commands take precedence over global
    /// commands.
    ///
    /// @param guild     the id of the guild or `null` if the command wasn't executed in a guild
    /// @param type      the type of the [CommandDefinition]
    /// @param predicate the [Predicate] the [CommandDefinition] must match
    /// @param <T>       a subtype of [CommandDefinition]
    /// @return an [Optional] holding the [CommandDefinition] or an empty [Optional] if no command was found
    public <T extends CommandDefinition> Optional<T> find(@Nullable Long guild, Class<T> type, Predicate<T> predicate) {
        Optional<T> found = guild == null ? Optional.empty() : search(guild, type, predicate);
        return found.or(() -> search(null, type, predicate));
    }

    private <T extends CommandDefinition> Optional<T> search(@Nullable Long guild, Class<T> type, Predicate<T> predicate) {
        return commands.entrySet().stream()
                .filter(entry -> Objects.equals(entry.getKey().guild(), guild))
                .flatMap(entry -> entry.getValue().stream())
                .filter(type::isInstance)
                .map(type::cast)
                .filter(predicate)
                .findFirst();
    }

    /// Gets the [CommandDefinition]s of all runtime commands of all guilds and of the global ones.
    ///
    /// @return a [List] of [CommandDefinition]s
    public List<CommandDefinition> all() {
        return snapshot().values().stream().flatMap(Collection::stream).toList();
    }

    /// Gets the [CommandData] of all global runtime commands.
    ///
    /// @param localizationFunction the [LocalizationFunction] to set
    /// @return a [List] of [CommandData]
    public List<CommandData> global(LocalizationFunction localizationFunction) {
        return data(snapshot().entrySet().stream()
                .filter(entry -> entry.getKey().guild() == null)
                .flatMap(entry -> entry.getValue().stream())
                .toList(), localizationFunction);
    }

    /// Gets the [CommandData] of all guild runtime commands.
    ///
    /// @param localizationFunction the [LocalizationFunction] to set
    /// @return a [Map] of guild ids and the [CommandData] of their commands
    public Map<Long, List<CommandData>> byGuild(LocalizationFunction localizationFunction) {
        Map<Long, List<CommandDefinition>> byGuild = new HashMap<>();
        snapshot().forEach((key, definitions) -> {
            if (key.guild() != null) {
                byGuild.computeIfAbsent(key.guild(), _ -> new ArrayList<>()).addAll(definitions);
            }
        });
        Map<Long, List<CommandData>> data = new HashMap<>();
        byGuild.forEach((guild, definitions) -> data.put(guild, data(definitions, localizationFunction)));
        return data;
    }

    private static List<CommandData> data(Collection<CommandDefinition> definitions, LocalizationFunction localizationFunction) {
        return List.copyOf(CommandUpdater.commandData(definitions, localizationFunction));
    }

    private synchronized Map<Key, List<CommandDefinition>> snapshot() {
        return Map.copyOf(commands);
    }

    private record Key(@Nullable Long guild, String name) { }
}
