package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.JDACommands;
import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.definitions.description.MethodDescription;
import io.github.kaktushose.jdac.definitions.description.ParameterDescription;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition.CommandConfig;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.Command;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/// Representation of a user or message context command that gets registered at runtime instead of being defined by an
/// annotated method. Use [#message(String, CommandConfig, Class)] or [#user(String, CommandConfig, Class)] to
/// create one.
///
/// ```java
/// RuntimeContextCommand<Message> quote = RuntimeContextCommand.message(
///         "Quote message",
///         null,
///         QuoteHandler.class
/// );
///
/// jdaCommands.register(Set.of(guildId), quote);
/// jdaCommands.updateGuildCommands(List.of(guild));
/// ```
///
/// @param name    the name of the command
/// @param type    the [Command.Type] of the command, either [Command.Type#USER] or [Command.Type#MESSAGE]
/// @param config  the [CommandConfig] or `null` if the global [CommandConfig] should be used
/// @param handler the [Handler] class that gets instantiated and called when the command is executed
/// @param <T>     the type of the target, [Member] for user and [Message] for message context commands
/// @see JDACommands#register(java.util.Set, RuntimeContextCommand)
@UnstableApi
public record RuntimeContextCommand<T>(
        String name,
        Command.Type type,
        @Nullable CommandConfig config,
        Class<? extends Handler<T>> handler
) {

    /// Constructs a new message context command.
    ///
    /// @param name    the name of the command
    /// @param config  the [CommandConfig] or `null` if the global [CommandConfig] should be used
    /// @param handler the [Handler] class that gets called with the target [Message]
    /// @return the [RuntimeContextCommand]
    public static RuntimeContextCommand<Message> message(String name, @Nullable CommandConfig config, Class<? extends Handler<Message>> handler) {
        return new RuntimeContextCommand<>(name, Command.Type.MESSAGE, config, handler);
    }

    /// Constructs a new user context command. Because the target is a [Member], the command can only be used in guilds.
    ///
    /// @param name    the name of the command
    /// @param config  the [CommandConfig] or `null` if the global [CommandConfig] should be used
    /// @param handler the [Handler] class that gets called with the target [Member]
    /// @return the [RuntimeContextCommand]
    public static RuntimeContextCommand<Member> user(String name, @Nullable CommandConfig config, Class<? extends Handler<Member>> handler) {
        return new RuntimeContextCommand<>(name, Command.Type.USER, config, handler);
    }

    /// Transforms this command into a [ContextCommandDefinition].
    ///
    /// The definition belongs to the [Handler] class, which gets instantiated like an interaction controller.
    ///
    /// @param globalConfig the global [CommandConfig] to use if this command doesn't define its own
    /// @return the [ContextCommandDefinition] of this command
    /// @throws InvalidDeclarationException if a user context command can be used outside of guilds
    @ApiStatus.Internal
    @SuppressWarnings("unchecked")
    public ContextCommandDefinition toDefinition(CommandConfig globalConfig) {
        CommandConfig commandConfig = config == null ? globalConfig : config;
        if (type == Command.Type.USER && !List.of(commandConfig.context()).equals(List.of(InteractionContextType.GUILD))) {
            throw new InvalidDeclarationException("member-context-guild");
        }
        Class<?> target = type == Command.Type.USER ? Member.class : Message.class;
        MethodDescription method = RuntimeCommand.method(
                handler,
                name,
                List.of(
                        new ParameterDescription(CommandEvent.class, new Class<?>[0], "event", List.of()),
                        new ParameterDescription(target, new Class<?>[0], "target", List.of())
                ),
                (instance, arguments) -> ((Handler<T>) instance).handle((CommandEvent) Objects.requireNonNull(arguments.getFirst()), (T) Objects.requireNonNull(arguments.getLast()))
        );
        return new ContextCommandDefinition(RuntimeCommand.clazz(method), method, List.of(), new ContextSignature(name), type, commandConfig);
    }

    /// Handles the execution of a [RuntimeContextCommand].
    ///
    /// Implementations get instantiated like interaction controllers. Annotate them with
    /// [`@RuntimeInteraction`][io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction] to get one
    /// instance per [`Runtime`]({@docRoot}/index.html#runtime-concept-heading).
    ///
    /// @param <T> the type of the target
    public interface Handler<T> {

        /// Handles the execution of a [RuntimeContextCommand].
        ///
        /// @param event  the corresponding [CommandEvent]
        /// @param target the target of the command
        /// @throws Exception any [Exception], which gets handled like an exception of an annotated command
        void handle(CommandEvent event, T target) throws Exception;
    }
}
