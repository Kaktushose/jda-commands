package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.JDACommands;
import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.annotations.constraints.Max;
import io.github.kaktushose.jdac.annotations.constraints.Min;
import io.github.kaktushose.jdac.definitions.description.*;
import io.github.kaktushose.jdac.definitions.description.reflective.ReflectiveDescriptor;
import io.github.kaktushose.jdac.definitions.interactions.AutoCompleteDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition.CommandConfig;
import io.github.kaktushose.jdac.dispatching.events.Event;
import io.github.kaktushose.jdac.dispatching.events.interactions.AutoCompleteEvent;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.dispatching.validation.internal.Validators;
import io.github.kaktushose.jdac.embeds.error.ErrorMessageFactory;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.message.resolver.MessageResolver;
import net.dv8tion.jda.api.interactions.commands.Command.Choice;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.stream.Stream;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// Representation of a slash command that gets registered at runtime instead of being defined by an annotated method.
/// Use this if the options of the command are only known at runtime. Otherwise, a class annotated with
/// [`@RuntimeInteraction`][io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction] can be registered
/// with [JDACommands#register(Class, String, String, Set)].
///
/// Runtime commands get executed like annotated commands, thus type adapting, middlewares and the
/// [ErrorMessageFactory] work the same way. Like for annotated commands, the name can consist of up to three labels
/// to define sub commands and sub command groups. All runtime commands registered together must share the same root
/// name.
///
/// ```java
/// RuntimeCommand install = new RuntimeCommand(
///         "plugin install",
///         "Install the plugin",
///         List.of(new RuntimeCommand.Option(String.class, "version", "The plugin version", true)),
///         null,
///         InstallHandler.class
/// );
/// RuntimeCommand uninstall = new RuntimeCommand("plugin uninstall", "Uninstall the plugin", List.of(), null, UninstallHandler.class);
///
/// jdaCommands.register(Set.of(guildId), install, uninstall);
/// jdaCommands.updateGuildCommands(List.of(guild));
/// ```
///
/// @param name        the name of the command
/// @param description the description of the command
/// @param options     a [List] of [Option]s in the order they are defined in
/// @param config      the [CommandConfig] or `null` if the global [CommandConfig] should be used
/// @param handler     the [Handler] class that gets instantiated and called when the command is executed
/// @see JDACommands#register(Set, RuntimeCommand...)
/// @see JDACommands#register(Class, String, String, Set)
@UnstableApi
public record RuntimeCommand(
        String name,
        String description,
        List<Option> options,
        @Nullable CommandConfig config,
        Class<? extends Handler> handler
) {

    /// Transforms this command into a [SlashCommandDefinition].
    ///
    /// The definition belongs to the [Handler] class, which gets instantiated like an interaction controller. Its
    /// [Invoker] calls the [Handler] with the [CommandEvent] and the type adapted option values.
    ///
    /// @param globalConfig    the global [CommandConfig] to use if this command doesn't define its own
    /// @param messageResolver the [MessageResolver] to resolve the default description with
    /// @param validators      the [Validators] to check the constraints of the options with
    /// @return the [SlashCommandDefinition] of this command
    /// @throws InvalidDeclarationException if an option type doesn't support its minimum or maximum
    @ApiStatus.Internal
    public SlashCommandDefinition toDefinition(CommandConfig globalConfig, MessageResolver messageResolver, Validators validators) {
        List<ParameterDescription> parameters = new ArrayList<>();
        List<OptionDataDefinition> optionDefinitions = new ArrayList<>();
        parameters.add(new ParameterDescription(CommandEvent.class, new Class<?>[0], "event", List.of()));
        for (Option option : options) {
            ParameterDescription parameter = new ParameterDescription(option.type(), new Class<?>[0], option.name(), constraints(option));
            Class<?> resolvedType = OptionDataDefinition.resolveType(option.type(), parameter);
            parameters.add(parameter);
            optionDefinitions.add(new OptionDataDefinition(
                    option.type(),
                    resolvedType,
                    OptionDataDefinition.optionType(resolvedType),
                    option.optional(),
                    option.autoComplete() == null ? null : autoComplete(option.name(), option.autoComplete()),
                    option.name(),
                    option.description(),
                    option.choices(),
                    OptionDataDefinition.indexConstraints(parameter, validators, resolvedType)
            ));
        }
        MethodDescription method = method(handler, name, parameters, (instance, arguments) -> {
            List<@Nullable Object> values = new ArrayList<>(arguments);
            CommandEvent event = (CommandEvent) Objects.requireNonNull(values.removeFirst());
            ((Handler) instance).handle(event, Collections.unmodifiableList(values));
        });
        return new SlashCommandDefinition(
                clazz(method),
                method,
                List.of(),
                config == null ? globalConfig : config,
                new SlashSignature(name, description.isBlank() ? messageResolver.resolve("jdac$no-description", Locale.ENGLISH) : description),
                optionDefinitions
        );
    }

    private static List<AnnotationDescription<?>> constraints(Option option) {
        return Stream.<Annotation>concat(
                        Stream.ofNullable(option.min()).map(MinValue::new),
                        Stream.ofNullable(option.max()).map(MaxValue::new)
                )
                .<AnnotationDescription<?>>map(RuntimeCommand::annotation)
                .toList();
    }

    private static AnnotationDescription<?> annotation(Annotation annotation) {
        List<AnnotationDescription<?>> meta = Arrays.stream(annotation.annotationType().getAnnotations())
                .<AnnotationDescription<?>>map(it -> new AnnotationDescription<>(it, List.of()))
                .toList();
        return new AnnotationDescription<>(annotation, meta);
    }

    private static AutoCompleteDefinition autoComplete(String option, Class<? extends AutoCompleteHandler> handler) {
        MethodDescription method = method(
                handler,
                option,
                List.of(new ParameterDescription(AutoCompleteEvent.class, new Class<?>[0], "event", List.of())),
                (instance, arguments) -> ((AutoCompleteHandler) instance).handle((AutoCompleteEvent) Objects.requireNonNull(arguments.getFirst()))
        );
        return new AutoCompleteDefinition(clazz(method), method, Set.of());
    }

    /// Describes a method of a handler class that calls the given [Body] with the handler instance and the arguments.
    ///
    /// @param owner      the handler [Class] the method belongs to
    /// @param name       the name of the method
    /// @param parameters the [ParameterDescription]s of the method
    /// @param body       the [Body] to call
    /// @return the [MethodDescription]
    static MethodDescription method(Class<?> owner, String name, List<ParameterDescription> parameters, Body body) {
        Invoker invoker = (instance, arguments) -> {
            try {
                body.invoke(Objects.requireNonNull(instance), arguments);
            } catch (Throwable throwable) {
                throw new InvocationTargetException(throwable);
            }
            return null;
        };
        return new MethodDescription(owner, void.class, void.class, name, Modifier.PUBLIC, parameters, List.of(), invoker);
    }

    /// Calls a handler instance with the arguments of an invocation.
    interface Body {

        /// Calls the handler.
        ///
        /// @param instance  the handler instance
        /// @param arguments the arguments of the invocation
        /// @throws Exception any [Exception] of the handler
        void invoke(Object instance, SequencedCollection<@Nullable Object> arguments) throws Exception;
    }

    /// Describes the class of the given method with the annotations of the class and its package, holding only this
    /// method.
    ///
    /// @param method the [MethodDescription]
    /// @return the [ClassDescription]
    static ClassDescription clazz(MethodDescription method) {
        ClassDescription owner = new ReflectiveDescriptor().describe(method.declaringClass());
        return new ClassDescription(
                owner.clazz(), owner.name(), owner.packageDescription(), owner.annotations(), List.of(method)
        );
    }

    /// Representation of a runtime command option.
    ///
    /// @param type         the [Class] the option value gets type adapted to. This also determines the [OptionType]
    /// @param name         the name of the command option
    /// @param description  the description of the command option
    /// @param optional     whether this command option is optional. If an optional option is missing, the [Handler]
    ///                     receives `null` or the default value of a primitive type
    /// @param autoComplete the [AutoCompleteHandler] class of this option or `null` if it has no auto complete
    /// @param choices      the [Choice]s of this option, empty if the value can be chosen freely
    /// @param min          the minimum value or, for a [String], the minimum length, `null` if there is none
    /// @param max          the maximum value or, for a [String], the maximum length, `null` if there is none
    public record Option(
            Class<?> type,
            String name,
            String description,
            boolean optional,
            @Nullable Class<? extends AutoCompleteHandler> autoComplete,
            List<Choice> choices,
            @Nullable Long min,
            @Nullable Long max
    ) {

        /// Constructs a new Option.
        ///
        /// @throws InvalidDeclarationException if the type is [Optional] or an [Event]
        public Option {
            if (type == Optional.class || Event.class.isAssignableFrom(type)) {
                throw new InvalidDeclarationException("invalid-option-data", entry("type", type.getName()), entry("guessedType", ""));
            }
            choices = List.copyOf(choices);
        }

        /// Constructs a new Option without auto complete, choices, minimum and maximum.
        ///
        /// @param type        the [Class] the option value gets type adapted to
        /// @param name        the name of the command option
        /// @param description the description of the command option
        /// @param optional    whether this command option is optional
        /// @throws InvalidDeclarationException if the type is [Optional] or an [Event]
        public Option(Class<?> type, String name, String description, boolean optional) {
            this(type, name, description, optional, null, List.of(), null, null);
        }

        /// Creates a copy of this option with the given [AutoCompleteHandler].
        ///
        /// @param autoComplete the [AutoCompleteHandler] class to use
        /// @return the new [Option]
        public Option withAutoComplete(Class<? extends AutoCompleteHandler> autoComplete) {
            return new Option(type, name, description, optional, autoComplete, choices, min, max);
        }

        /// Creates a copy of this option with the given [Choice]s.
        ///
        /// @param choices the [Choice]s to use
        /// @return the new [Option]
        public Option withChoices(Choice... choices) {
            return new Option(type, name, description, optional, autoComplete, List.of(choices), min, max);
        }

        /// Creates a copy of this option with the given minimum, which Discord enforces like [Min].
        ///
        /// @param min the minimum value or, for a [String], the minimum length
        /// @return the new [Option]
        public Option withMin(long min) {
            return new Option(type, name, description, optional, autoComplete, choices, min, max);
        }

        /// Creates a copy of this option with the given maximum, which Discord enforces like [Max].
        ///
        /// @param max the maximum value or, for a [String], the maximum length
        /// @return the new [Option]
        public Option withMax(long max) {
            return new Option(type, name, description, optional, autoComplete, choices, min, max);
        }
    }

    /// A [Min] constraint of an [Option].
    ///
    /// @param value the minimum value or length
    private record MinValue(long value) implements Min {

        @Override
        public Class<? extends Annotation> annotationType() {
            return Min.class;
        }
    }

    /// A [Max] constraint of an [Option].
    ///
    /// @param value the maximum value or length
    private record MaxValue(long value) implements Max {

        @Override
        public Class<? extends Annotation> annotationType() {
            return Max.class;
        }
    }

    /// Handles the auto complete of an [Option].
    ///
    /// Implementations get instantiated like interaction controllers. Annotate them with
    /// [`@RuntimeInteraction`][io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction] to get one
    /// instance per [`Runtime`]({@docRoot}/index.html#runtime-concept-heading).
    public interface AutoCompleteHandler {

        /// Handles the auto complete of an [Option].
        ///
        /// @param event the corresponding [AutoCompleteEvent]
        /// @throws Exception any [Exception], which gets handled like an exception of an annotated auto complete
        void handle(AutoCompleteEvent event) throws Exception;
    }

    /// Handles the execution of a [RuntimeCommand].
    ///
    /// Implementations get instantiated like interaction controllers. Annotate them with
    /// [`@RuntimeInteraction`][io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction] to get one
    /// instance per [`Runtime`]({@docRoot}/index.html#runtime-concept-heading).
    public interface Handler {

        /// Handles the execution of a [RuntimeCommand].
        ///
        /// @param event     the corresponding [CommandEvent]
        /// @param arguments the type adapted option values in the order of [RuntimeCommand#options()]. Missing optional
        ///                  options are `null` or the default value of a primitive type
        /// @throws Exception any [Exception], which gets handled like an exception of an annotated command
        void handle(CommandEvent event, List<@Nullable Object> arguments) throws Exception;
    }
}
