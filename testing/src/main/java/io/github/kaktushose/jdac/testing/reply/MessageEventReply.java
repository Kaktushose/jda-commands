package io.github.kaktushose.jdac.testing.reply;

import io.github.kaktushose.jdac.definitions.interactions.CustomId;
import io.github.kaktushose.jdac.testing.TestScenario.Context;
import io.github.kaktushose.jdac.testing.invocation.components.ButtonInvocation;
import io.github.kaktushose.jdac.testing.invocation.components.EntitySelectInvocation;
import io.github.kaktushose.jdac.testing.invocation.components.StringSelectInvocation;
import io.github.kaktushose.jdac.testing.invocation.internal.ReplyableInvocation;
import io.github.kaktushose.jdac.testing.reply.internal.EventReply;
import net.dv8tion.jda.api.components.ActionComponent;
import net.dv8tion.jda.api.components.MessageTopLevelComponentUnion;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class MessageEventReply extends EventReply {

    private final MessageData reply;
    private final List<ActionComponent> components;

    public MessageEventReply(ReplyableInvocation<?> invocation, Context context, MessageData data) {
        super(invocation, context);
        reply = data;
        components = reply.getComponents().stream()
                .filter(ActionRow.class::isInstance)
                .map(ActionRow.class::cast)
                .flatMap(it -> it.getComponents().stream())
                .map(ActionComponent.class::cast).toList();
    }

    public String content() {
        return reply.getContent();
    }

    /// Gets the top-level components of the reply.
    ///
    /// @return a [List] of [MessageTopLevelComponentUnion]s
    public List<MessageTopLevelComponentUnion> topLevelComponents() {
        return reply.getComponents();
    }

    public List<MessageEmbed> embeds() {
        return reply.getEmbeds();
    }

    public ButtonInvocation button(String button) {
        return button(context.klass(), button);
    }

    /// Clicks a button that is defined in the given class.
    ///
    /// @param origin the [Class] defining the button
    /// @param button the name of the button method
    /// @return the [ButtonInvocation]
    public ButtonInvocation button(Class<?> origin, String button) {
        return new ButtonInvocation(context, customId(origin, button), invocation.lastMessage());
    }

    public StringSelectInvocation stringSelect(String menu) {
        return new StringSelectInvocation(context, customId(context.klass(), menu), invocation.lastMessage());
    }

    public EntitySelectInvocation entitySelect(String menu) {
        return new EntitySelectInvocation(context, customId(context.klass(), menu), invocation.lastMessage());
    }

    public List<ActionComponent> components() {
        return components;
    }

    public Optional<Button> findButton(String component) {
        return findComponent(component, Button.class);
    }

    public Optional<StringSelectMenu> findStringSelect(String component) {
        return findComponent(component, StringSelectMenu.class);
    }

    public Optional<EntitySelectMenu> findEntitySelect(String component) {
        return findComponent(component, EntitySelectMenu.class);
    }

    private <T extends ActionComponent> Optional<T> findComponent(String component, Class<T> type) {
        String definitionId = definitionId(context.klass(), component);
        return components.stream()
                .filter(type::isInstance)
                .filter(it -> it.getCustomId() != null)
                .filter(it -> CustomId.fromMerged(it.getCustomId()).definitionId().equals(definitionId))
                .findAny()
                .map(type::cast);
    }

    public boolean isEdit() {
        return reply instanceof MessageEditData;
    }

    public MessageCreateData asCreateData() {
        if (reply instanceof MessageCreateData data) {
            return data;
        } else if (reply instanceof MessageEditData data) {
            return MessageCreateData.fromEditData(data);
        } else {
            throw new IllegalStateException();
        }
    }

    public MessageEditData asEditData() {
        if (reply instanceof MessageEditData data) {
            return data;
        } else if (reply instanceof MessageCreateData data) {
            return MessageEditData.fromCreateData(data);
        } else {
            throw new IllegalStateException();
        }
    }

    @Nullable public MessageEditData lastMessage() {
        return invocation.lastMessage();
    }

    private String customId(Class<?> origin, String component) {
        return new CustomId(runtimeId(origin, component), definitionId(origin, component)).merged();
    }

    private String runtimeId(Class<?> origin, String component) {
        String definitionId = definitionId(origin, component);
        return components.stream()
                .map(ActionComponent::getCustomId)
                .filter(Objects::nonNull)
                .map(CustomId::fromMerged)
                .filter(it -> it.definitionId().equals(definitionId))
                .findAny()
                .map(CustomId::runtimeId)
                .orElseThrow();
    }

    private String definitionId(Class<?> origin, String component) {
        return String.valueOf((origin.getName() + component).hashCode());
    }
}
