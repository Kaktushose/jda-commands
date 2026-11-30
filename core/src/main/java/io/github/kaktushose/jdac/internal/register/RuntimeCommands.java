package io.github.kaktushose.jdac.internal.register;

import io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction;
import io.github.kaktushose.jdac.definitions.interactions.InteractionDefinition;
import io.github.kaktushose.jdac.definitions.interactions.InteractionRegistry;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition.CommandConfig;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashCommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashSignature;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// Builds the [CommandDefinition]s of runtime commands defined by classes annotated with [RuntimeInteraction] and
/// registers the components and modals of runtime command classes.
@ApiStatus.Internal
public final class RuntimeCommands {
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

    private static String name(CommandDefinition definition) {
        return Objects.requireNonNull(definition.signature()).name();
    }
}
