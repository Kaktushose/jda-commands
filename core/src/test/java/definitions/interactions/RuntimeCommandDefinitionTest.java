package definitions.interactions;

import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.annotations.interactions.ReplyConfig;
import io.github.kaktushose.jdac.definitions.interactions.InteractionDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition.CommandConfig;
import io.github.kaktushose.jdac.definitions.interactions.command.OptionDataDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.RuntimeCommand;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashCommandDefinition;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.internal.Helpers;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import definitions.TestHelpers;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class RuntimeCommandDefinitionTest {

    private static final CommandConfig GLOBAL = new CommandConfig();

    private static SlashCommandDefinition definition(Class<? extends RuntimeCommand.Handler> handler, RuntimeCommand.Option... options) {
        return new RuntimeCommand("install", "Install the plugin", List.of(options), null, handler)
                .toDefinition(GLOBAL, TestHelpers.MESSAGE_RESOLVER, TestHelpers.validators);
    }

    @Test
    void command_withPrimitiveOption_shouldBuildCorrectDefinition() {
        SlashCommandDefinition definition = definition(RecordingHandler.class, new RuntimeCommand.Option(long.class, "count", "How many", false));

        OptionDataDefinition option = definition.commandOptions().getFirst();
        assertEquals("install", definition.signature().name());
        assertEquals(long.class, option.declaredType());
        assertEquals(Long.class, option.resolvedType());
        assertEquals(OptionType.INTEGER, option.optionType());
        assertEquals(CommandScope.GLOBAL, definition.commandConfig().scope());
        assertEquals(RecordingHandler.class, definition.classDescription().clazz());
    }

    @Test
    void option_withMinAndMax_shouldSetValueRange() {
        RuntimeCommand.Option count = new RuntimeCommand.Option(int.class, "count", "How many", false).withMin(1).withMax(10);

        OptionData option = definition(RecordingHandler.class, count).commandOptions().getFirst().toJDAEntity();

        assertEquals(1L, option.getMinValue());
        assertEquals(10L, option.getMaxValue());
    }

    @Test
    void option_withMinAndMaxOnString_shouldSetLengthRange() {
        RuntimeCommand.Option version = new RuntimeCommand.Option(String.class, "version", "Version", false).withMin(3).withMax(8);

        OptionData option = definition(RecordingHandler.class, version).commandOptions().getFirst().toJDAEntity();

        assertEquals(3, option.getMinLength());
        assertEquals(8, option.getMaxLength());
    }

    @Test
    void option_withMinOnBoolean_shouldThrowInvalidDeclarationException() {
        RuntimeCommand.Option flag = new RuntimeCommand.Option(Boolean.class, "flag", "Flag", false).withMin(1);

        assertThrows(InvalidDeclarationException.class, () -> definition(RecordingHandler.class, flag));
    }

    @Test
    void handler_withReplyConfig_shouldUseHandlerReplyConfig() {
        SlashCommandDefinition definition = definition(EphemeralHandler.class);

        assertTrue(Helpers.replyConfig(definition, new InteractionDefinition.ReplyConfig()).ephemeral());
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
        public void handle(CommandEvent event, List<Object> arguments) {
            received.add(event);
            received.addAll(arguments);
        }
    }

    public static class FailingHandler implements RuntimeCommand.Handler {
        @Override
        public void handle(CommandEvent event, List<Object> arguments) {
            throw new AssertionError("broken");
        }
    }

    @ReplyConfig(ephemeral = true)
    public static class EphemeralHandler implements RuntimeCommand.Handler {
        @Override
        public void handle(CommandEvent event, List<Object> arguments) {}
    }
}
