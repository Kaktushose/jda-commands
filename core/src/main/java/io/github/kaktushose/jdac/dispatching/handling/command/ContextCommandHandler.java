package io.github.kaktushose.jdac.dispatching.handling.command;

import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.ContextCommandDefinition;
import io.github.kaktushose.jdac.dispatching.Runtime;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.dispatching.handling.EventHandler;
import io.github.kaktushose.jdac.exceptions.InternalException;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.property.JDACProperty;
import io.github.kaktushose.jdac.property.internal.JDACInternalProperties;
import io.github.kaktushose.jdac.property.internal.JDACIntrospectionImpl;
import net.dv8tion.jda.api.events.interaction.command.GenericContextInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.UserContextInteractionEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.util.List;

@ApiStatus.Internal
public final class ContextCommandHandler extends EventHandler<GenericContextInteractionEvent<?>> {

    public ContextCommandHandler(JDACIntrospectionImpl introspection) {
        super(introspection);
    }

    @Override
    @Nullable protected PreparationResult prepare(GenericContextInteractionEvent<?> event, Runtime runtime) {
        String name = event.getFullCommandName();
        Long guild = event.getGuild() == null ? null : event.getGuild().getIdLong();
        CommandDefinition command = runtimeIntrospection.get(JDACInternalProperties.RUNTIME_COMMANDS)
                .find(guild, ContextCommandDefinition.class, it -> named(it, name) && it.commandType() == event.getCommandType())
                .orElseGet(() -> interactionRegistry.find(ContextCommandDefinition.class, it -> named(it, name) && it.commandType() == event.getCommandType())
                        .stream()
                        .findFirst()
                        .orElse(null));
        if (command == null) {
            log.warn("Received unknown context command \"{}\", it was probably unregistered without updating the commands", name);
            event.deferReply(true).queue();
            Helpers.sendTimedOutMessage(event, event.getHook(), errorMessageFactory, runtimeIntrospection.get(JDACProperty.GLOBAL_REPLY_CONFIG));
            return null;
        }

        Object target = event.getTarget();
        if (event instanceof UserContextInteractionEvent userEvent) {
            target = userEvent.getTargetMember();
            if (target == null) {
                throw new InternalException("null-member-context-command");
            }
        }

        return new PreparationResult(command, List.of(new CommandEvent(), target));
    }
}
