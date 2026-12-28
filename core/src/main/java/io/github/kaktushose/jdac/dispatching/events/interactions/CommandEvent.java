package io.github.kaktushose.jdac.dispatching.events.interactions;

import io.github.kaktushose.jdac.dispatching.context.InvocationContext;
import io.github.kaktushose.jdac.dispatching.events.Event;
import io.github.kaktushose.jdac.dispatching.events.ModalReplyableEvent;
import io.github.kaktushose.jdac.dispatching.handling.command.OptionConverter;
import io.github.kaktushose.jdac.dispatching.reply.internal.ReplyAction;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.internal.AdaptingFailedException;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.property.JDACProperty;
import io.github.kaktushose.proteus.conversion.ConversionResult;
import net.dv8tion.jda.api.events.interaction.command.GenericCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;

import java.lang.invoke.MethodType;
import java.util.Optional;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;
import static io.github.kaktushose.jdac.property.internal.IntrospectionAccess.scopedInvocationContext;

/// This class is a subclass of [Event]. It provides additional features for replying to a [GenericCommandInteractionEvent].
///
/// @see Event
/// @see ModalReplyableEvent
public final class CommandEvent extends ModalReplyableEvent<GenericCommandInteractionEvent> {

    /// Returns the underlying [GenericCommandInteractionEvent] and casts it to the given type.
    ///
    /// @param type a subtype of [GenericCommandInteractionEvent], like [SlashCommandInteractionEvent]
    /// @param <T>  a subtype of [GenericCommandInteractionEvent]
    /// @return [T] the event
    public <T extends GenericCommandInteractionEvent> T jdaEvent(Class<T> type) {
        return type.cast(jdaEvent());
    }

    /// Gets the value of a command option, adapted to the given type with the registered type adapters. This works for
    /// every slash command and is meant for commands registered at runtime with
    /// [JDA CommandData][io.github.kaktushose.jdac.definitions.interactions.CommandSession#register(java.util.Set, net.dv8tion.jda.api.interactions.commands.build.CommandData, io.github.kaktushose.jdac.definitions.interactions.command.CommandTarget)],
    /// whose options aren't method parameters.
    ///
    /// If the value can't be adapted, the same error message as for a method parameter is sent and the execution of
    /// the method ends by an exception that must not be caught. Therefore, this method must be called on the thread
    /// executing the command method. If the type of the option can't be adapted to the given type at all, a
    /// [ConfigurationException] is thrown.
    ///
    /// @param name the name of the option
    /// @param type the [Class] to adapt the value to
    /// @param <T>  the type to adapt the value to
    /// @return an [Optional] holding the value or an empty [Optional] if the option wasn't provided
    @SuppressWarnings("unchecked")
    public <T> Optional<T> option(String name, Class<T> type) {
        OptionMapping mapping = jdaEvent().getOption(name);
        if (mapping == null) {
            return Optional.empty();
        }
        Class<?> target = MethodType.methodType(type).wrap().returnType();
        return switch (OptionConverter.convert(mapping, target)) {
            case ConversionResult.Success<?>(Object value, boolean _) -> Optional.of(type.isPrimitive() ? (T) value : type.cast(value));
            case ConversionResult.Failure<?> failure -> throw failed(name, mapping, target, failure);
        };
    }

    private RuntimeException failed(String name, OptionMapping mapping, Class<?> target, ConversionResult.Failure<?> failure) {
        if (failure.errorType() != ConversionResult.Failure.ErrorType.MAPPING_FAILED) {
            return new ConfigurationException("option-conversion",
                    entry("option", name),
                    entry("optionType", mapping.getType().name()),
                    entry("target", target.getName()),
                    entry("message", failure.detailedMessage()));
        }
        InvocationContext<?> context = scopedInvocationContext();
        new ReplyAction(context.replyConfig()).reply(JDACProperty.ERROR_MESSAGE_FACTORY.scopedGet()
                .getTypeAdaptingFailedMessage(Helpers.errorContext(jdaEvent(), context.definition(), name), failure));
        return new AdaptingFailedException(name);
    }

    @Override
    public void deferReply(boolean ephemeral) {
        jdaEvent().deferReply(ephemeral).complete();
    }
}
