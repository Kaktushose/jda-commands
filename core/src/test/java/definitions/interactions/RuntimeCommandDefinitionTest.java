package definitions.interactions;

import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition.CommandConfig;
import io.github.kaktushose.jdac.definitions.interactions.command.OptionDataDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.RuntimeCommand;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashCommandDefinition;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import definitions.TestHelpers;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class RuntimeCommandDefinitionTest {

    private static final CommandConfig GLOBAL = new CommandConfig();

    private static SlashCommandDefinition definition(Class<? extends RuntimeCommand.Handler> handler, RuntimeCommand.Option... options) {
        return new RuntimeCommand("install", "Install the plugin", List.of(options), null, handler)
                .toDefinition(GLOBAL, TestHelpers.MESSAGE_RESOLVER);
    }

    @Test
    void command_withPrimitiveOption_shouldBuildCorrectDefinition() {
        SlashCommandDefinition definition = definition(RecordingHandler.class, new RuntimeCommand.Option(long.class, "count", "How many", false));

        OptionDataDefinition option = definition.commandOptions().getFirst();
        assertEquals("install", definition.name());
        assertEquals(long.class, option.declaredType());
        assertEquals(Long.class, option.resolvedType());
        assertEquals(OptionType.INTEGER, option.optionType());
        assertEquals(CommandScope.GLOBAL, definition.commandConfig().scope());
        assertEquals(RecordingHandler.class, definition.classDescription().clazz());
    }

    @Test
    void invoker_withArguments_shouldPassEventAndArgumentsToHandler() throws Exception {
        CommandEvent event = mock(CommandEvent.class);
        RecordingHandler handler = new RecordingHandler();

        definition(RecordingHandler.class).methodDescription().invoker().invoke(handler, new ArrayList<>(List.of(event, "1.2")));

        assertEquals(List.of(event, "1.2"), handler.received);
    }

    @Test
    void invoker_withFailingHandler_shouldThrowInvocationTargetException() {
        InvocationTargetException error = assertThrows(InvocationTargetException.class,
                () -> definition(FailingHandler.class).methodDescription().invoker()
                        .invoke(new FailingHandler(), new ArrayList<>(List.of(mock(CommandEvent.class)))));
        assertInstanceOf(AssertionError.class, error.getCause());
    }

    public static class RecordingHandler implements RuntimeCommand.Handler {
        private final List<Object> received = new ArrayList<>();

        @Override
        public void handle(@NonNull CommandEvent event, @NonNull List<Object> arguments) {
            received.add(event);
            received.addAll(arguments);
        }
    }

    public static class FailingHandler implements RuntimeCommand.Handler {
        @Override
        public void handle(@NonNull CommandEvent event, @NonNull List<Object> arguments) {
            throw new AssertionError("broken");
        }
    }
}
