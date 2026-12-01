package io.github.kaktushose.jdac.dispatching.handling.command;

import io.github.kaktushose.jdac.exceptions.InternalException;
import io.github.kaktushose.proteus.Proteus;
import io.github.kaktushose.proteus.conversion.ConversionResult;
import io.github.kaktushose.proteus.type.Type;
import net.dv8tion.jda.api.entities.IMentionable;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.unions.GuildChannelUnion;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import org.jetbrains.annotations.ApiStatus;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// Adapts the value of a command option to the requested type with the registered type adapters.
@ApiStatus.Internal
public final class OptionConverter {

    private OptionConverter() { }

    /// Adapts the value of the given [OptionMapping] to the given type.
    ///
    /// @param mapping the [OptionMapping] holding the value
    /// @param target  the type to adapt the value to, primitive types must already be wrapped
    /// @return the [ConversionResult]
    @SuppressWarnings("unchecked")
    public static ConversionResult<?> convert(OptionMapping mapping, Class<?> target) {
        return Proteus.global().convert(value(mapping), (Type<Object>) type(mapping), (Type<Object>) Type.of(target));
    }

    private static Type<?> type(OptionMapping optionMapping) {
        OptionType type = optionMapping.getType();
        return switch (type) {
            case STRING -> Type.of(String.class);
            case INTEGER -> Type.of(Long.class);
            case BOOLEAN -> Type.of(Boolean.class);
            case USER -> {
                Member member = optionMapping.getAsMember();
                if (member == null) {
                    yield Type.of(User.class);
                }
                yield Type.of(Member.class);
            }
            case CHANNEL -> Type.of(GuildChannelUnion.class);
            case ROLE -> Type.of(Role.class);
            case MENTIONABLE -> Type.of(IMentionable.class);
            case NUMBER -> Type.of(Double.class);
            case ATTACHMENT -> Type.of(Message.Attachment.class);
            case UNKNOWN, SUB_COMMAND, SUB_COMMAND_GROUP -> throw new InternalException(
                    "invalid-option-type", entry("type", type.name())
            );
        };
    }

    private static Object value(OptionMapping optionMapping) {
        return switch (optionMapping.getType()) {
            case STRING -> optionMapping.getAsString();
            case INTEGER -> optionMapping.getAsLong();
            case BOOLEAN -> optionMapping.getAsBoolean();
            case USER -> {
                Member member = optionMapping.getAsMember();
                if (member == null) {
                    yield optionMapping.getAsUser();
                }
                yield member;
            }
            case CHANNEL -> optionMapping.getAsChannel();
            case ROLE -> optionMapping.getAsRole();
            case MENTIONABLE -> optionMapping.getAsMentionable();
            case NUMBER -> optionMapping.getAsDouble();
            case ATTACHMENT -> optionMapping.getAsAttachment();
            case UNKNOWN, SUB_COMMAND, SUB_COMMAND_GROUP -> throw new InternalException(
                    "invalid-option-type", entry("type", optionMapping.getName())
            );
        };
    }

    /// Ends the execution of a command after the value of an option couldn't be adapted and the user was informed.
    /// The [io.github.kaktushose.jdac.dispatching.handling.EventHandler] doesn't send an error message for it.
    public static final class AdaptingFailedException extends RuntimeException {

        /// Constructs a new AdaptingFailedException.
        ///
        /// @param option the name of the option
        public AdaptingFailedException(String option) {
            super("Type adapting of option %s failed".formatted(option), null, false, false);
        }
    }
}
