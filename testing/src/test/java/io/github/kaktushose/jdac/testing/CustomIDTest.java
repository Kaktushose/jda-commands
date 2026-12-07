package io.github.kaktushose.jdac.testing;

import io.github.kaktushose.jdac.annotations.interactions.Button;
import io.github.kaktushose.jdac.annotations.interactions.Command;
import io.github.kaktushose.jdac.annotations.interactions.Interaction;
import io.github.kaktushose.jdac.annotations.interactions.Modal;
import io.github.kaktushose.jdac.definitions.interactions.CustomId;
import io.github.kaktushose.jdac.dispatching.events.ModalReplyableEvent;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.dispatching.events.interactions.ComponentEvent;
import io.github.kaktushose.jdac.dispatching.events.interactions.ModalEvent;
import io.github.kaktushose.jdac.dispatching.reply.Component;
import io.github.kaktushose.jdac.testing.invocation.commands.SlashCommandInvocation;
import io.github.kaktushose.jdac.testing.reply.MessageEventReply;
import io.github.kaktushose.jdac.testing.reply.ModalEventReply;
import net.dv8tion.jda.api.components.textdisplay.TextDisplay;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class CustomIDTest {
    private static TestScenario scenario;

    @BeforeAll
    static void init() {
        scenario = TestScenario.create(TestController.class);
    }

    @Test
    void customIdButtonTest() {
        MessageEventReply reply = scenario.slash("id button").invoke();
        String raw = reply.asCreateData().getComponents().get(0).asActionRow().getButtons().getFirst().getCustomId();
        CustomId customId = CustomId.fromMerged(raw);
        Assertions.assertEquals("My Payload", customId.payload());
    }

    @Test
    void customIdModalReply() {
        ModalEventReply reply = scenario.slash("id modal").invokeModal();
        String raw = reply.modal().getId();
        CustomId customId = CustomId.fromMerged(raw);
        Assertions.assertEquals("My Modal Payload", customId.payload());
    }

    @Interaction
    public static class TestController {

        @Command(value = "id button")
        public void onButton(CommandEvent event) {
            event.with()
                    .components(Component.button("customIdButton")
                            .payload("My Payload"))
                    .reply();
        }

        @Command(value = "id modal")
        public void onModal(CommandEvent event) {
            event.replyModal(TestController.class, "testModal", TextDisplay.of("content"), "My Modal Payload");
        }

        @Button("The button")
        public void customIdButton(ComponentEvent event) {
            event.reply();
        }

        @Modal("The modal")
        public void testModal(ModalEvent event) {
            event.reply("Yes!");
        }
    }
}
