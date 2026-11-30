package io.github.kaktushose.jdac.testing;

import io.github.kaktushose.jdac.annotations.interactions.Command;
import io.github.kaktushose.jdac.annotations.interactions.Interaction;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.interactions.commands.Command.Type;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DynamicCommandTest {

    @Test
    void dynamicCommands_atStartup_shouldNotBeRegistered() {
        TestScenario scenario = TestScenario.create(TestController.class);

        List<String> names = scenario.commands().stream().map(CommandData::getName).distinct().toList();

        assertEquals(List.of("greet"), names);
    }

    @Interaction
    public static class TestController {

        @Command("greet")
        public void onGreet(CommandEvent event) {
            event.reply("Hello");
        }

        @Command(dynamic = true)
        public void onTag(CommandEvent event, String version) {
            event.reply(version);
        }

        @Command(type = Type.MESSAGE, dynamic = true)
        public void onQuote(CommandEvent event, Message message) {
            event.reply(message.getContentRaw());
        }
    }
}
