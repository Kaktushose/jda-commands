package io.github.kaktushose.jdac.internal;

import io.github.kaktushose.jdac.JDACBuilder;
import io.github.kaktushose.jdac.annotations.interactions.CommandConfig;
import io.github.kaktushose.jdac.annotations.interactions.Permissions;
import io.github.kaktushose.jdac.annotations.interactions.ReplyConfig;
import io.github.kaktushose.jdac.definitions.description.ClassDescription;
import io.github.kaktushose.jdac.definitions.description.MethodDescription;
import io.github.kaktushose.jdac.definitions.description.ParameterDescription;
import io.github.kaktushose.jdac.definitions.features.internal.Invokable;
import io.github.kaktushose.jdac.definitions.interactions.AutoCompleteDefinition;
import io.github.kaktushose.jdac.definitions.interactions.InteractionDefinition;
import io.github.kaktushose.jdac.definitions.interactions.MethodBuildContext;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.embeds.error.ErrorMessageFactory;
import io.github.kaktushose.jdac.embeds.error.ErrorMessageFactory.ErrorContext;
import io.github.kaktushose.jdac.exceptions.InternalException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.exceptions.internal.JDACException;
import io.github.kaktushose.jdac.internal.logging.JDACLogger;
import io.github.kaktushose.jdac.message.emoji.EmojiSource;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.detached.IDetachableEntity;
import net.dv8tion.jda.api.entities.emoji.ApplicationEmoji;
import net.dv8tion.jda.api.events.interaction.GenericInteractionCreateEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.utils.Result;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.lang.annotation.Annotation;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static dev.goldmensch.fluava.Bundle.log;
import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// Collection of helper methods that are used inside the framework.
@ApiStatus.Internal
public final class Helpers {

    /// Gets the human-readable representation of an [OptionMapping].
    ///
    /// @param optionMapping the [OptionMapping] to return the human-readable representation for
    /// @return the human-readable representation
    public static String humanReadableType(OptionMapping optionMapping) {
        return switch (optionMapping.getType()) {
            case STRING -> "String";
            case INTEGER -> "Long";
            case BOOLEAN -> "Boolean";
            case USER -> {
                Member member = optionMapping.getAsMember();
                if (member == null) {
                    yield "User";
                }
                yield "Member";
            }
            case CHANNEL -> "Channel";
            case ROLE -> "Role";
            case MENTIONABLE -> "Mentionable (Role, User, Member)";
            case NUMBER -> "Double";
            case ATTACHMENT -> "Attachment";
            case UNKNOWN, SUB_COMMAND, SUB_COMMAND_GROUP -> throw new InternalException(
                    "invalid-option-type", entry("type", optionMapping)
            );
        };
    }

    /// Extracts the permissions from a [MethodBuildContext]. This combines the permissions of the method and the class.
    ///
    /// @param context the [MethodBuildContext] to extract the permissions from
    /// @return a possibly-empty set of all permissions
    public static Set<String> permissions(MethodBuildContext context) {
        var permission = context.method().findAnnotation(Permissions.class);

        if (permission.isPresent()) {
            HashSet<String> mergedPermissions = new HashSet<>(context.permissions());
            mergedPermissions.addAll(Set.of(permission.get().value()));
            return Collections.unmodifiableSet(mergedPermissions);
        }
        return context.permissions();
    }

    public static void checkSignature(MethodDescription method, SequencedCollection<Class<?>> methodSignature) {
        var parameters = method.parameters().stream()
                .map(ParameterDescription::type)
                .toList();
        if (!parameters.equals(methodSignature)) {

            String prefix = !parameters.isEmpty() && parameters.getFirst().equals(methodSignature.getFirst())
                    ? ""
                    : JDACException.errorMessage("incorrect-method-signature", entry("parameter", methodSignature.getFirst().getName()));

            throw new InvalidDeclarationException("incorrect-method-signature",
                    entry("prefix", prefix),
                    entry("expected", methodSignature.stream().toList().toString()),
                    entry("actual", method.parameters().stream().map(ParameterDescription::type).toList().toString())
            );
        }
    }

    /// Checks that a [dynamic][io.github.kaktushose.jdac.annotations.interactions.Command#dynamic()] command doesn't
    /// define a name or a description.
    ///
    /// @param clazz   the [ClassDescription] declaring the method
    /// @param method  the [MethodDescription] of the command
    /// @param command the [io.github.kaktushose.jdac.annotations.interactions.Command] annotation of the method
    /// @throws InvalidDeclarationException if a dynamic command defines a name or a description
    public static void checkDynamic(ClassDescription clazz, MethodDescription method, io.github.kaktushose.jdac.annotations.interactions.Command command) {
        if (command.dynamic() && (!command.value().isEmpty() || !command.desc().equals("N/A"))) {
            throw new InvalidDeclarationException("dynamic-command-signature", entry("method", methodName(clazz, method)));
        }
    }

    /// Checks that the given name of a slash command has at most three labels, the maximum sub command groups and sub
    /// commands allow.
    ///
    /// @param name   the full name of the command
    /// @param method the name of the method defining the command, used in the error message
    /// @throws InvalidDeclarationException if the name has more than three labels
    public static void checkCommandName(String name, String method) {
        if (name.split(" ").length > 3) {
            throw new InvalidDeclarationException("command-name-length", entry("name", name), entry("method", method));
        }
    }

    /// The name of a method in the form `Class.method`, as used in error messages and as display name of commands
    /// without a signature.
    ///
    /// @param clazz  the [ClassDescription] declaring the method
    /// @param method the [MethodDescription]
    /// @return the name of the method
    public static String methodName(ClassDescription clazz, MethodDescription method) {
        return "%s.%s".formatted(clazz.name(), method.name());
    }

    /// Finds the [AutoCompleteDefinition] handling an option of a slash command. Only auto completes with a rule naming
    /// the command, a prefix of it or the method are considered. Of those, the one with a rule naming the option is
    /// chosen, otherwise the first one with a rule for all options.
    ///
    /// @param autoCompletes the [AutoCompleteDefinition]s to search
    /// @param command       the full name of the command or an empty [String] if it has no signature
    /// @param method        the name of the method defining the command
    /// @param option        the name of the option
    /// @param displayName   the name of the command used in the error message
    /// @return the [AutoCompleteDefinition] or `null` if none or more than one handle the option
    @Nullable public static AutoCompleteDefinition findAutoComplete(Collection<AutoCompleteDefinition> autoCompletes,
                                                          String command,
                                                          String method,
                                                          String option,
                                                          String displayName) {
        var candidates = autoCompletes.stream()
                .filter(definition -> definition.rules().stream()
                        .map(AutoCompleteDefinition.AutoCompleteRule::command)
                        .anyMatch(it -> (!command.isEmpty() && command.startsWith(it)) || it.equals(method))
                ).toList();
        var possibleAutoCompletes = candidates.stream()
                .filter(definition -> definition.rules().stream()
                        .flatMap(rule -> rule.options().stream())
                        .anyMatch(it -> it.equals(option))
                ).toList();
        if (possibleAutoCompletes.size() > 1) {
            JDACLogger.getLogger(Helpers.class).error(JDACException.errorMessage("multiple-autocomplete",
                    entry("name", option),
                    entry("command", displayName),
                    entry("possibleAutoCompletes", possibleAutoCompletes.stream().map(AutoCompleteDefinition::displayName).collect(Collectors.joining("\n     -> "))
                    )));
            return null;
        }
        if (possibleAutoCompletes.isEmpty()) {
            return candidates.stream()
                    .filter(definition -> definition.rules().stream()
                            .anyMatch(rule -> rule.options().isEmpty())
                    ).findFirst().orElse(null);
        }
        return possibleAutoCompletes.getFirst();
    }

    /// The exception thrown when a dynamic command is transformed without a signature.
    ///
    /// @param definition the [CommandDefinition] without a signature
    /// @return the [IllegalStateException]
    public static IllegalStateException missingSignature(CommandDefinition definition) {
        return new IllegalStateException("Dynamic command %s has no signature".formatted(definition.displayName()));
    }

    public static void checkSignatureUserContext(MethodDescription method) {
        var parameters = method.parameters().stream()
                .map(ParameterDescription::type)
                .toList();
        if (!(parameters.equals(List.of(CommandEvent.class, User.class)) || parameters.equals(List.of(CommandEvent.class, Member.class)))) {

            String prefix = !parameters.isEmpty() && parameters.getFirst().equals(CommandEvent.class)
                    ? ""
                    : JDACException.errorMessage("incorrect-method-signature", entry("parameter", CommandEvent.class.getName()));

            throw new InvalidDeclarationException("incorrect-method-signature",
                    entry("prefix", prefix),
                    entry("expected", "[%s, %s OR %s]".formatted(CommandEvent.class, User.class, Member.class)),
                    entry("actual", method.parameters().stream().map(ParameterDescription::type).toList().toString())
            );
        }
    }

    public static void checkParametrizedType(Type type, Class<?> klass, Class<?> typeArgument) {
        if (!(type instanceof ParameterizedType parameterizedType)
                || parameterizedType.getActualTypeArguments().length != 1
                || parameterizedType.getActualTypeArguments()[0] != typeArgument
        ) {
            throw new InvalidDeclarationException(
                    "invalid-parameterized-type",
                    entry("class", klass.getSimpleName()),
                    entry("type", typeArgument.getSimpleName())
            );
        }
    }

    public static void checkDetached(IDetachableEntity entity, Class<?> origin) {
        if (entity.isDetached()) {
            throw new IllegalArgumentException(JDACException.errorMessage("detached-entity", entry("class", origin.getName())));
        }
    }

    public static InvalidDeclarationException jdaException(IllegalArgumentException cause, InteractionDefinition definition) {
        return new InvalidDeclarationException(
                "jda-exception",
                entry("cause", cause.getMessage()),
                entry("type", definition.displayName()),
                entry("class", definition.classDescription().name()),
                entry("method", definition.methodDescription().name())
        );
    }

    /// Sends the [timed out message][ErrorMessageFactory#getTimedOutComponentMessage(GenericInteractionCreateEvent)]
    /// for an interaction that can't be executed. The interaction must already be acknowledged.
    ///
    /// @param event       the [GenericInteractionCreateEvent] of the interaction
    /// @param hook        the [InteractionHook] of the interaction
    /// @param factory     the [ErrorMessageFactory] to use
    /// @param replyConfig the [InteractionDefinition.ReplyConfig] to use
    public static void sendTimedOutMessage(GenericInteractionCreateEvent event, InteractionHook hook,
                                           ErrorMessageFactory factory, InteractionDefinition.ReplyConfig replyConfig) {
        hook.setEphemeral(true)
                .sendMessage(new MessageCreateBuilder()
                        .useComponentsV2()
                        .setComponents(factory.getTimedOutComponentMessage(event))
                        .build())
                .setSuppressedNotifications(replyConfig.silent())
                .setAllowedMentions(replyConfig.allowedMentions())
                .queue();
    }

    public static boolean isValidWithoutComponents(Message message) {
        var data = new MessageCreateBuilder().applyMessage(message);
        data.setComponents();
        return data.isValid();
    }

    /// The [InteractionDefinition.ReplyConfig] that should be used when sending replies.
    ///
    /// @param definition the [`interaction definition`][Invokable] to build the [InteractionDefinition.ReplyConfig] from
    /// @param fallback   the [InteractionDefinition.ReplyConfig] to use as a fallback
    /// @implNote This will first attempt to use the [ReplyConfig] annotation of the method and then of the class. If
    /// neither is present will fall back to the global [InteractionDefinition.ReplyConfig] provided by [JDACBuilder].
    public static InteractionDefinition.ReplyConfig replyConfig(Invokable definition, InteractionDefinition.ReplyConfig fallback) {
        return computeConfig(
                ReplyConfig.class,
                definition.classDescription(),
                definition.methodDescription(),
                InteractionDefinition.ReplyConfig::new,
                fallback
        );
    }

    /// The [CommandDefinition.CommandConfig] that should be used when registering commands.
    ///
    /// @param context the [MethodBuildContext] to build the [CommandDefinition.CommandConfig] from
    /// @implNote This will first attempt to use the [CommandConfig] annotation of the method and then of the class. If
    /// neither is present will fall back to the global [CommandDefinition.CommandConfig] provided by [JDACBuilder].
    public static CommandDefinition.CommandConfig commandConfig(MethodBuildContext context) {
        return computeConfig(
                CommandConfig.class,
                context.clazz(),
                context.method(),
                CommandDefinition.CommandConfig::new,
                context.globalCommandConfig()
        );
    }

    /// Computes a config like [ReplyConfig] or [CommandConfig].
    ///
    /// This will first attempt to use the config annotation of  the method and then of the class. If neither is present
    /// will fall back to the provided fallback.
    ///
    /// @param annotation the [Annotation] defining the config
    /// @param clazz      a [ClassDescription] where the annotation could be present
    /// @param method     a [MethodDescription] where the annotation could be present
    /// @param mapper     a [Function] to map the annotation to the representing data class
    /// @param fallback   the fallback to use if no annotations are present
    /// @param <A>        the annotation type of the config
    /// @param <C>        the data class representing the config/ annotation
    /// @return C
    private static <A extends Annotation, C> C computeConfig(Class<A> annotation,
                                                             ClassDescription clazz,
                                                             MethodDescription method,
                                                             Function<A, C> mapper,
                                                             C fallback) {
        var clazzAnn = clazz.findAnnotation(annotation);
        var methodAnn = method.findAnnotation(annotation);

        if (clazzAnn.isEmpty() && methodAnn.isEmpty()) {
            return fallback;
        }

        return methodAnn.map(mapper).orElseGet(() -> mapper.apply(clazzAnn.get()));
    }

    public static ErrorContext errorContext(GenericInteractionCreateEvent event, InteractionDefinition definition) {
        return errorContext(event, definition, null);
    }

    /// Creates an [ErrorContext] for an option read with
    /// [io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent#option(String, Class)].
    ///
    /// @param event      the [GenericInteractionCreateEvent] in whose execution the error occurred
    /// @param definition the [InteractionDefinition] of the interaction
    /// @param option     the name of the option or `null` if the error isn't about such an option
    /// @return the [ErrorContext]
    public static ErrorContext errorContext(GenericInteractionCreateEvent event, InteractionDefinition definition, @Nullable String option) {
        return new ErrorContext() {

            @Override
            public GenericInteractionCreateEvent event() {
                return event;
            }

            @Override
            public InteractionDefinition definition() {
                return definition;
            }

            @Override
            public @Nullable String option() {
                return option;
            }
        };
    }

    @SuppressWarnings("unchecked")
    public static <T> T castUnsafe(Object some) {
        return (T) some;
    }

    public static void registerAppEmojis(JDAContext context, Collection<EmojiSource> emojiSources) {
        context.performTask(jda -> emojiSources.stream()
                .map(EmojiSource::get)
                .map(Map::entrySet)
                .flatMap(Set::stream)
                .forEach(entry -> {
                    Result<ApplicationEmoji> result = jda.createApplicationEmoji(entry.getKey(), entry.getValue())
                            .mapToResult()
                            .complete();

                    if (result.isSuccess()) {
                        log.debug("Registered new application emoji with name {}", entry.getKey());
                        return;
                    }

                    if (result.isFailure() && result.getFailure() instanceof ErrorResponseException e) {
                        List<String> codes = e.getSchemaErrors()
                                .stream()
                                .map(ErrorResponseException.SchemaError::getErrors)
                                .flatMap(List::stream)
                                .map(ErrorResponseException.ErrorCode::getCode)
                                .toList();

                        if (codes.size() == 1 && codes.contains("APPLICATION_EMOJI_NAME_ALREADY_TAKEN")) {
                            log.debug("Application emoji with name {} already registered", entry.getKey());
                            return;
                        }
                    }

                    log.error("Couldn't register emoji with name {}", entry.getKey(), result.getFailure());
                }), true);
    }
}
