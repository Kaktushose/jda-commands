package io.github.kaktushose.jdac.dispatching;

import io.github.kaktushose.jdac.definitions.interactions.CustomId;
import io.github.kaktushose.jdac.definitions.interactions.InteractionDefinition.ReplyConfig;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.internal.logging.JDACLogger;
import io.github.kaktushose.jdac.property.JDACIntrospection;
import io.github.kaktushose.jdac.property.JDACProperty;
import io.github.kaktushose.jdac.property.internal.JDACIntrospectionImpl;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.events.interaction.GenericInteractionCreateEvent;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.GenericContextInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.GenericComponentInteractionCreateEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.hooks.SubscribeEvent;
import net.dv8tion.jda.api.interactions.ICustomIdInteraction;
import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/// Handles incoming [GenericInteractionCreateEvent]s and maps them to their corresponding [Runtime], creating new ones if needed.
@ApiStatus.Internal
public final class JDAEventListener extends ListenerAdapter {


    private static final Logger log = JDACLogger.getLogger(JDAEventListener.class);
    private final Map<String, Runtime> runtimes = new ConcurrentHashMap<>();
    private final JDACIntrospectionImpl introspection;
    private final RuntimeIdGenerator generator;

    public JDAEventListener(JDA jda, JDACIntrospectionImpl introspection) {
        this.introspection = introspection;
        this.generator = new RuntimeIdGenerator(jda.getShardInfo());
    }

    @Override
    @SubscribeEvent
    public void onGenericInteractionCreate(GenericInteractionCreateEvent jdaEvent) {
        checkRuntimesAlive();

        JDACIntrospectionImpl introspection = (JDACIntrospectionImpl) JDACIntrospection.accessScoped();
        Runtime runtime = switch (jdaEvent) {
            // always create new one for command events (starter)
            case SlashCommandInteractionEvent _, GenericContextInteractionEvent<?> _,
                 CommandAutoCompleteInteractionEvent _ ->
                    runtimes.compute(generator.next(), (id, _) -> Runtime.startNew(id, introspection, jdaEvent.getJDA()));
            // check events with custom id (components or modals)
            case ICustomIdInteraction interaction -> {
                if (!CustomId.isValid(interaction.getCustomId())) {
                    yield null;
                }
                CustomId customId = CustomId.fromMerged(interaction.getCustomId());
                if (customId.isBound()) {
                    yield runtimes.get(customId.runtimeId());
                }
                yield runtimes.compute(generator.next(), (id, _) -> Runtime.startNew(id, introspection, jdaEvent.getJDA()));
            }
            default -> null;
        };

        if (runtime != null) {
            log.debug("Found runtime with id {} for event {}", runtime.id(), jdaEvent);
            runtime.queueEvent(jdaEvent);
            return;
        }

        if (!(jdaEvent instanceof GenericComponentInteractionCreateEvent componentEvent && CustomId.isValid(componentEvent.getComponentId()))) {
            log.debug("Received unknown event: {}", jdaEvent);
            return;
        }



        if (Helpers.isValidWithoutComponents(componentEvent.getMessage())) {
            componentEvent.editComponents().queue();
        } else {
            componentEvent.deferReply(true).queue();
        }

        ReplyConfig replyConfig = introspection.get(JDACProperty.GLOBAL_REPLY_CONFIG);
        componentEvent.getHook()
                .sendMessageComponents(introspection.get(JDACProperty.ERROR_MESSAGE_FACTORY).getTimedOutComponentMessage(jdaEvent))
                .useComponentsV2()
                .setEphemeral(true)
                .setSuppressedNotifications(replyConfig.silent())
                .setAllowedMentions(replyConfig.allowedMentions())
                .queue();
    }

    private void checkRuntimesAlive() {
        runtimes.values().removeIf(Runtime::isClosed);
    }
}
