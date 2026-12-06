package io.github.kaktushose.jdac.dispatching.handling;

import io.github.kaktushose.jdac.definitions.interactions.InteractionDefinition;
import io.github.kaktushose.jdac.definitions.interactions.InteractionDefinition.ReplyConfig;
import io.github.kaktushose.jdac.definitions.interactions.InteractionRegistry;
import io.github.kaktushose.jdac.dispatching.Runtime;
import io.github.kaktushose.jdac.dispatching.context.InvocationContext;
import io.github.kaktushose.jdac.dispatching.handling.command.ContextCommandHandler;
import io.github.kaktushose.jdac.dispatching.handling.command.OptionConverter;
import io.github.kaktushose.jdac.dispatching.handling.command.SlashCommandHandler;
import io.github.kaktushose.jdac.dispatching.middleware.Middleware;
import io.github.kaktushose.jdac.dispatching.middleware.Priority;
import io.github.kaktushose.jdac.dispatching.middleware.internal.Middlewares;
import io.github.kaktushose.jdac.dispatching.reply.internal.ReplyAction;
import io.github.kaktushose.jdac.embeds.error.ErrorMessageFactory;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.internal.register.CommandRegistryImpl;
import io.github.kaktushose.jdac.property.JDACProperty;
import io.github.kaktushose.jdac.property.JDACScope;
import io.github.kaktushose.jdac.property.events.InteractionFinishedEvent;
import io.github.kaktushose.jdac.property.events.InteractionStartEvent;
import io.github.kaktushose.jdac.property.internal.JDACInternalProperties;
import io.github.kaktushose.jdac.property.internal.JDACIntrospectionImpl;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.events.interaction.GenericInteractionCreateEvent;
import net.dv8tion.jda.api.events.interaction.component.GenericComponentInteractionCreateEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.InvocationTargetException;
import java.util.SequencedCollection;
import java.util.function.BiConsumer;

/// Implementations of this class are handling specific [GenericInteractionCreateEvent]s.
///
/// Each [EventHandler] is split into 3 steps:
/// 1. Preparation ([EventHandler#prepare(GenericInteractionCreateEvent, Runtime)]):
/// In this step the [InvocationContext] is created from the jda event and the involved [Runtime].
///
/// 2. Middleware execution: In this step all registered [Middleware]s
/// are executed ordered by their [Priority].
///
/// 3. Invocation ([EventHandler#invoke(InvocationContext, Runtime, JDACIntrospectionImpl)]):
/// In this step the user implemented method is called with help of the right [InteractionDefinition]
@ApiStatus.Internal
public abstract sealed class EventHandler<T extends GenericInteractionCreateEvent>
        implements BiConsumer<T, Runtime>
        permits AutoCompleteHandler, ComponentHandler, ModalHandler, ContextCommandHandler, SlashCommandHandler {

    public static final ScopedValue<Boolean> INVOCATION_PERMITTED = ScopedValue.newInstance();

    public static final Logger log = LoggerFactory.getLogger(EventHandler.class);

    protected final JDACIntrospectionImpl runtimeIntrospection;
    protected final InteractionRegistry interactionRegistry;
    protected final CommandRegistryImpl commandRegistry;
    protected final ErrorMessageFactory errorMessageFactory;

    public EventHandler(JDACIntrospectionImpl runtimeIntrospection) {
        this.runtimeIntrospection = runtimeIntrospection;

        this.interactionRegistry = runtimeIntrospection.get(JDACInternalProperties.INTERACTION_REGISTRY);
        this.commandRegistry = runtimeIntrospection.get(JDACInternalProperties.COMMAND_REGISTRY_INTERNAL);
        this.errorMessageFactory = runtimeIntrospection.get(JDACProperty.ERROR_MESSAGE_FACTORY);
    }

    @Nullable protected abstract PreparationResult prepare(T event, Runtime runtime);

    @Override
    public final void accept(T e, Runtime runtime) {
        log.debug("Got event {}", e);

        JDACIntrospectionImpl preparationIntrospection = runtimeIntrospection.createChild(JDACScope.PREPARATION)
                .addFallback(JDACProperty.JDA_EVENT, _ -> e)
                .build();

        PreparationResult preparationResult = ScopedValue.where(JDACIntrospectionImpl.INTROSPECTION, preparationIntrospection)
                .call(() -> prepare(e, runtime));

        if (preparationResult == null || Thread.interrupted()) {
            log.debug("Interaction execution cancelled by preparation task");
            return;
        }

        InvocationContext<T> invocationContext =
                new InvocationContext<>(e, runtime.keyValueStore(), preparationResult.definition,
                        Helpers.replyConfig(preparationResult.definition, preparationIntrospection.get(JDACProperty.GLOBAL_REPLY_CONFIG)),
                        preparationResult.rawArguments);

        JDACIntrospectionImpl interactionIntrospection = preparationIntrospection.createChild(JDACScope.INTERACTION)
                .addFallback(JDACProperty.INVOCATION_CONTEXT, _ -> invocationContext)
                .build();

        ScopedValue.where(JDACIntrospectionImpl.INTROSPECTION, interactionIntrospection).run(() -> {
            log.debug("Executing middlewares...");

            Middlewares middlewares = JDACInternalProperties.MIDDLEWARES.scopedGet();
            middlewares.forOrdered(invocationContext.definition().classDescription().clazz(), middleware -> {
                log.debug("Executing middleware {}", middleware.getClass().getSimpleName());
                middleware.accept(invocationContext);
            });

            if (Thread.interrupted()) {
                log.debug("Interaction execution cancelled by middleware");
                return;
            }

            invoke(invocationContext, runtime, interactionIntrospection);
        });
    }

    private void invoke(InvocationContext<T> invocation, Runtime runtime, JDACIntrospectionImpl introspection) {
        SequencedCollection<@Nullable Object> arguments = invocation.arguments();

        var definition = invocation.definition();

        log.info("Executing interaction \"{}\" for user \"{}\"", definition.displayName(), invocation.event().getUser().getEffectiveName());
        try {
            introspection.publish(new InteractionStartEvent(invocation));

            if (Thread.interrupted()) {
                log.debug("Interaction execution cancelled by InteractionStartEvent subscriber");
                return;
            }

            log.debug("Invoking method \"{}.{}\" with following arguments: {}",
                    definition.classDescription().name(),
                    definition.methodDescription().name(),
                    arguments
            );
            Object instance = runtime.interactionInstance(definition.classDescription().clazz());

            ScopedValue.where(INVOCATION_PERMITTED, true).call(() -> definition.invoke(instance, invocation));
            introspection.publish(new InteractionFinishedEvent(invocation, null));
        } catch (Throwable throwable) {
            // this unwraps the underlying error in case of an exception inside the command class
            Throwable original = throwable instanceof InvocationTargetException ? throwable.getCause() : throwable;
            if (original instanceof OptionConverter.AdaptingFailedException) {
                log.debug("Interaction execution ended, type adapting of an option failed");
                introspection.publish(new InteractionFinishedEvent(invocation, null));
                return;
            }
            log.error("Interaction execution failed!", original);

            introspection.publish(new InteractionFinishedEvent(invocation, original));

            // 10062 is the error code for "Unknown interaction". In that case we cannot send any reply, not even the
            // error message.
            if (original instanceof ErrorResponseException errorResponse && errorResponse.getErrorCode() == 10062) {
                return;
            }

            boolean edit = invocation.replyConfig().editReply();
            if (invocation.event() instanceof GenericComponentInteractionCreateEvent componentEvent && !edit) {
                Message message = componentEvent.getMessage();
                if (Helpers.isValidWithoutComponents(message)) {
                    message.editMessageComponents().complete();
                } else {
                    edit = true;
                }
            }

            // we don't call invocation#cancel here so we have control over the edit behavior. If removing the component
            // would make the message invalid we just replace it with the error message
            ReplyConfig replyConfig = invocation.replyConfig();
            new ReplyAction(new ReplyConfig(
                    replyConfig.ephemeral(),
                    false,
                    false,
                    edit,
                    replyConfig.silent(),
                    replyConfig.allowedMentions()
            )
            ).reply(errorMessageFactory.getInteractionExecutionFailedMessage(invocation, original));
        }
    }

    public record PreparationResult(
            InteractionDefinition definition,
            SequencedCollection<@Nullable Object> rawArguments
    ) { }
}
