package io.github.kaktushose.jdac.testing;

import io.github.kaktushose.jdac.JDACommands;
import io.github.kaktushose.jdac.annotations.i18n.Bundle;
import io.github.kaktushose.jdac.annotations.interactions.AutoComplete;
import io.github.kaktushose.jdac.annotations.interactions.Button;
import io.github.kaktushose.jdac.annotations.interactions.Command;
import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.annotations.interactions.Interaction;
import io.github.kaktushose.jdac.annotations.interactions.Param;
import io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition.CommandConfig;
import io.github.kaktushose.jdac.definitions.interactions.command.RuntimeCommand;
import io.github.kaktushose.jdac.definitions.interactions.command.RuntimeCommand.Handler;
import io.github.kaktushose.jdac.definitions.interactions.command.RuntimeContextCommand;
import io.github.kaktushose.jdac.dispatching.events.interactions.AutoCompleteEvent;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.dispatching.events.interactions.ComponentEvent;
import io.github.kaktushose.jdac.dispatching.reply.Component;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.testing.invocation.commands.SlashCommandInvocation.Option;
import io.github.kaktushose.jdac.testing.reply.MessageEventReply;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.components.Component.Type;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.interactions.DiscordLocale;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.Command.Choice;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.requests.restaction.CommandListUpdateAction;
import net.dv8tion.jda.api.utils.cache.SnowflakeCacheView;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RuntimeCommandTest {

    private static final RuntimeCommand.Option VERSION = new RuntimeCommand.Option(String.class, "version", "Plugin version", true);

    private static TestScenario scenario;
    private static JDACommands jdaCommands;

    @BeforeAll
    static void init() {
        scenario = TestScenario.create(TestController.class);
        jdaCommands = scenario.jdaCommands();
    }

    @AfterEach
    void cleanup() {
        jdaCommands.unregister("install");
        jdaCommands.unregister(10L, "install");
        jdaCommands.unregister(11L, "install");
        jdaCommands.unregister("tag");
        jdaCommands.unregister(10L, "tag");
        jdaCommands.unregister("Quote");
        jdaCommands.unregister("Greet");
        jdaCommands.unregister("limit");
    }

    private static RuntimeCommand command(String name, Class<? extends Handler> handler, RuntimeCommand.Option... options) {
        return new RuntimeCommand(name, "Install the plugin", List.of(options), null, handler);
    }

    @Test
    void runtimeCommandTest() {
        jdaCommands.register(Set.of(), command("install", EchoHandler.class, VERSION));

        assertEquals("1.2", scenario.slash("install").option("version", Option.string("1.2")).invoke().content());
        assertEquals("null", scenario.slash("install").invoke().content());
    }

    @Test
    void primitiveOptionTest() {
        RuntimeCommand.Option count = new RuntimeCommand.Option(long.class, "count", "How many", false);
        jdaCommands.register(Set.of(), command("install", TypeHandler.class, count));

        assertEquals("Long", scenario.slash("install").option("count", Option.integer(5)).invoke().content());
    }

    @Test
    void minMaxTest() {
        RuntimeCommand.Option count = new RuntimeCommand.Option(long.class, "count", "How many", false).withMin(1).withMax(10);
        jdaCommands.register(Set.of(), command("limit", TypeHandler.class, count));

        jdaCommands.updateGlobalCommands();

        DataObject option = scenario.command("limit").orElseThrow().toData().getArray("options").getObject(0);
        assertEquals(1, option.getLong("min_value"));
        assertEquals(10, option.getLong("max_value"));
    }

    @Test
    void choicesTest() {
        RuntimeCommand.Option channel = VERSION.withChoices(new Choice("Stable", "1.2"), new Choice("Beta", "1.3"));
        jdaCommands.register(Set.of(), command("install", EchoHandler.class, channel));

        jdaCommands.updateGlobalCommands();

        assertEquals(List.of("Stable", "Beta"), scenario.command("install").orElseThrow().getOptions().getFirst().getChoices().stream().map(Choice::getName).toList());
    }

    @Test
    void subcommandTest() {
        jdaCommands.register(Set.of(), command("install plugin", NameHandler.class), command("install theme dark", NameHandler.class));

        assertEquals("install plugin", scenario.slash("install plugin").invoke().content());
        assertEquals("install theme dark", scenario.slash("install theme dark").invoke().content());
        assertThrows(InvalidDeclarationException.class,
                () -> jdaCommands.register(Set.of(), command("install", OkHandler.class), command("other", OkHandler.class)));
    }

    @Test
    void sameNameInGuildsTest() {
        jdaCommands.register(Set.of(10L), command("install", OkHandler.class));
        jdaCommands.register(Set.of(11L), command("install", FailingHandler.class));

        assertEquals("ok", scenario.slash("install").guild(guild(10L, new ArrayList<>())).invoke().content());
        assertEquals(Type.CONTAINER, scenario.slash("install").guild(guild(11L, new ArrayList<>())).invoke().topLevelComponents().getFirst().getType());
    }

    @Test
    void unregisterGuildTest() {
        jdaCommands.register(Set.of(10L, 11L), command("install", OkHandler.class));

        assertTrue(jdaCommands.unregister(10L, "install"));
        assertFalse(jdaCommands.unregister(10L, "install"));

        assertEquals("ok", scenario.slash("install").guild(guild(11L, new ArrayList<>())).invoke().content());
        assertUnknown(scenario.slash("install").guild(guild(10L, new ArrayList<>())).invoke());
    }

    @Test
    void unknownCommandTest() {
        jdaCommands.register(Set.of(), command("install", OkHandler.class));

        assertTrue(jdaCommands.unregister("install"));

        assertUnknown(scenario.slash("install").invoke());
    }

    @Test
    void handlerExceptionTest() {
        jdaCommands.register(Set.of(), command("install", FailingHandler.class));

        assertEquals(Type.CONTAINER, scenario.slash("install").invoke().topLevelComponents().getFirst().getType());
    }

    @Test
    void nameClashTest() {
        jdaCommands.register(Set.of(10L), command("install", OkHandler.class));

        assertThrows(ConfigurationException.class, () -> jdaCommands.register(Set.of(10L, 11L), command("install", OkHandler.class)));
        assertThrows(ConfigurationException.class, () -> jdaCommands.register(Set.of(), command("install", OkHandler.class)));
        assertThrows(ConfigurationException.class, () -> jdaCommands.register(Set.of(), command("fixed", OkHandler.class)));
        assertThrows(ConfigurationException.class, () -> jdaCommands.register(Set.of(), command("group", OkHandler.class)));
        assertUnknown(scenario.slash("install").guild(guild(11L, new ArrayList<>())).invoke());
        assertEquals("fixed", scenario.slash("fixed").invoke().content());
    }

    @Test
    void invalidCommandTest() {
        RuntimeCommand.Option required = new RuntimeCommand.Option(String.class, "required", "Required", false);
        RuntimeCommand.Option thread = new RuntimeCommand.Option(Thread.class, "thread", "No type adapter", false);
        RuntimeCommand.Option[] tooMany = Collections.nCopies(26, VERSION).toArray(RuntimeCommand.Option[]::new);
        List<RuntimeCommand> invalid = List.of(
                command("Upper", OkHandler.class),
                command("install", OkHandler.class, VERSION, required),
                command("install", OkHandler.class, VERSION, VERSION),
                command("install", OkHandler.class, tooMany)
        );

        for (RuntimeCommand command : invalid) {
            assertThrows(InvalidDeclarationException.class, () -> jdaCommands.register(Set.of(), command), command.toString());
            assertFalse(jdaCommands.unregister(command.name()));
        }
        assertThrows(ConfigurationException.class, () -> jdaCommands.register(Set.of(), command("install", OkHandler.class, thread)));
        assertFalse(jdaCommands.unregister("install"));
        assertThrows(InvalidDeclarationException.class, () -> new RuntimeCommand.Option(Optional.class, "maybe", "Optional", true));
        assertThrows(InvalidDeclarationException.class, () -> new RuntimeCommand.Option(CommandEvent.class, "event", "Event", false));
    }

    @Test
    void registryTest() {
        jdaCommands.register(Set.of(10L, 11L), command("install", OkHandler.class));

        assertTrue(jdaCommands.commands().isTaken(10L, "install"));
        assertFalse(jdaCommands.commands().isTaken(12L, "install"));
        assertFalse(jdaCommands.commands().isTaken(null, "install"));
        assertTrue(jdaCommands.commands().isTaken(null, "group"));
        assertEquals(1, jdaCommands.commands().entries().stream().filter(entry -> entry.name().equals("install")).count());
        assertEquals(OkHandler.class, jdaCommands.commands()
                .find(10L, net.dv8tion.jda.api.interactions.commands.Command.Type.SLASH, "install")
                .orElseThrow()
                .definition()
                .classDescription()
                .clazz());
        assertTrue(jdaCommands.commands().find(12L, net.dv8tion.jda.api.interactions.commands.Command.Type.SLASH, "install").isEmpty());
    }

    @Test
    void controllerTest() {
        jdaCommands.register(TagController.class, "tag", "Shows the tag", Set.of());

        assertEquals("1 Kaktushose", scenario.slash("tag show").option("user", Option.string("Kaktushose")).invoke().content());
        assertEquals("1", scenario.slash("tag show").invoke().content());
        assertEquals("deleted", scenario.slash("tag admin delete").invoke().content());
    }

    @Test
    void contextCommandTest() {
        Message message = mock(Message.class);
        when(message.getContentRaw()).thenReturn("Hello");
        jdaCommands.register(TagController.class, "tag", "Shows the tag", Set.of(10L));

        assertEquals("> Hello", scenario.context("Quote message", message).guild(guild(10L, new ArrayList<>())).invoke().content());
        assertThrows(ConfigurationException.class, () -> jdaCommands.register(TagController.class, "other", "Shows the tag", Set.of(10L)));
    }

    @Test
    void runtimeContextCommandTest() {
        Message message = mock(Message.class);
        Member member = mock(Member.class);
        when(message.getContentRaw()).thenReturn("Hello");
        when(member.getEffectiveName()).thenReturn("Kaktushose");
        jdaCommands.register(Set.of(), RuntimeContextCommand.message("Quote", null, QuoteHandler.class));
        jdaCommands.register(Set.of(), RuntimeContextCommand.user("Greet", null, GreetHandler.class));

        assertEquals("> Hello", scenario.context("Quote", message).invoke().content());
        assertEquals("Hi Kaktushose", scenario.context("Greet", member).invoke().content());
        CommandConfig everywhere = CommandConfig.of(config -> config.context(InteractionContextType.GUILD, InteractionContextType.BOT_DM));
        assertThrows(InvalidDeclarationException.class, () -> jdaCommands.register(Set.of(), RuntimeContextCommand.user("Wave", everywhere, GreetHandler.class)));
    }

    @Test
    void autoCompleteTest() {
        jdaCommands.register(Set.of(), command("install", OkHandler.class, VERSION.withAutoComplete(VersionCompletion.class)));
        jdaCommands.register(TagController.class, "tag", "Shows the tag", Set.of());

        assertEquals("1.2", scenario.autoComplete("install", "version").invoke().getFirst().getAsString());
        assertEquals("Kaktushose", scenario.autoComplete("tag show", "user").invoke().getFirst().getAsString());
    }

    @Test
    void localizationTest() {
        jdaCommands.register(TagController.class, "tag", "Shows the tag", Set.of());

        jdaCommands.updateGlobalCommands();

        DataObject show = scenario.command("tag").orElseThrow().toData().getArray("options")
                .stream(DataArray::getObject)
                .filter(option -> option.getString("name").equals("show"))
                .findFirst()
                .orElseThrow();
        assertEquals("Shows the localized tag", show.getObject("description_localizations").getString(DiscordLocale.ENGLISH_US.getLocale()));
    }

    @Test
    void controllerComponentTest() {
        jdaCommands.register(TagController.class, "tag", "Shows the tag", Set.of());

        MessageEventReply reply = scenario.slash("tag show").invoke();

        assertEquals("confirmed", reply.button(TagController.class, "onConfirm").invoke().content());
    }

    @Test
    void invalidControllerTest() {
        assertThrows(InvalidDeclarationException.class, () -> jdaCommands.register(Object.class, "tag", "Shows the tag", Set.of()));
        assertFalse(jdaCommands.unregister("tag"));
    }

    @Test
    void componentTest() {
        jdaCommands.register(Set.of(), command("install", PageHandler.class));

        MessageEventReply reply = scenario.slash("install").invoke();

        assertEquals("2", reply.button("onPage").invoke().content());
    }

    @Test
    void handlerComponentTest() {
        jdaCommands.register(Set.of(), command("install", ConfirmHandler.class));

        MessageEventReply reply = scenario.slash("install").invoke();

        assertEquals("confirmed", reply.button(ConfirmHandler.class, "onConfirm").invoke().content());
    }

    @Test
    void contextHandlerComponentTest() {
        jdaCommands.register(Set.of(), RuntimeContextCommand.message("Quote", null, ConfirmQuoteHandler.class));

        MessageEventReply reply = scenario.context("Quote", mock(Message.class)).invoke();

        assertEquals("confirmed", reply.button(ConfirmQuoteHandler.class, "onConfirm").invoke().content());
    }

    @Test
    void guildCommandUpdateTest() {
        CommandConfig global = CommandConfig.of(config -> config.scope(CommandScope.GLOBAL));
        jdaCommands.register(Set.of(10L), new RuntimeCommand("install", "Install the plugin", List.of(), global, OkHandler.class));
        List<CommandData> first = new ArrayList<>();
        List<CommandData> second = new ArrayList<>();

        jdaCommands.updateGuildCommands(List.of(guild(10L, first), guild(11L, second)));

        assertEquals(List.of("install"), first.stream().map(CommandData::getName).toList());
        assertTrue(second.isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void allGuildsUpdateTest() {
        JDA jda = mock(JDA.class);
        JDACommands own = new TestScenario.Builder(jda, TestController.class).create().jdaCommands();
        own.register(Set.of(10L, 11L), command("install", OkHandler.class));
        List<CommandData> first = new ArrayList<>();
        List<CommandData> second = new ArrayList<>();
        Guild ten = guild(10L, first);
        Guild eleven = guild(11L, second);
        SnowflakeCacheView<Guild> cache = mock(SnowflakeCacheView.class);
        when(cache.stream()).thenReturn(Stream.of(ten, eleven));
        when(jda.getGuildCache()).thenReturn(cache);

        own.updateGuildCommands();

        assertEquals(List.of("install"), first.stream().map(CommandData::getName).toList());
        assertEquals(List.of("install"), second.stream().map(CommandData::getName).toList());
    }

    private static void assertUnknown(MessageEventReply reply) {
        String text = reply.topLevelComponents().getFirst().asContainer().getComponents().stream()
                .filter(component -> component.getType() == Type.TEXT_DISPLAY)
                .map(component -> component.asTextDisplay().getContent())
                .collect(Collectors.joining("\n"));
        assertTrue(text.contains("no longer available"), text);
    }

    private static Guild guild(long id, List<CommandData> sent) {
        Guild guild = mock(Guild.class);
        CommandListUpdateAction action = mock(CommandListUpdateAction.class);
        when(guild.getIdLong()).thenReturn(id);
        when(guild.updateCommands()).thenReturn(action);
        when(action.addCommands(anyCollection())).then(invocation -> {
            sent.addAll(invocation.getArgument(0));
            return action;
        });
        return guild;
    }

    public static class OkHandler implements Handler {
        @Override
        public void handle(CommandEvent event, List<Object> arguments) {
            event.reply("ok");
        }
    }

    public static class EchoHandler implements Handler {
        @Override
        public void handle(CommandEvent event, List<Object> arguments) {
            event.reply(String.valueOf(arguments.getFirst()));
        }
    }

    public static class TypeHandler implements Handler {
        @Override
        public void handle(CommandEvent event, List<Object> arguments) {
            event.reply(arguments.getFirst().getClass().getSimpleName());
        }
    }

    public static class NameHandler implements Handler {
        @Override
        public void handle(CommandEvent event, List<Object> arguments) {
            event.reply(event.jdaEvent().getFullCommandName());
        }
    }

    public static class ConfirmHandler implements Handler {
        @Override
        public void handle(CommandEvent event, List<Object> arguments) {
            event.with().components("onConfirm").reply("confirm?");
        }

        @Button("Confirm")
        public void onConfirm(ComponentEvent event) {
            event.reply("confirmed");
        }
    }

    public static class ConfirmQuoteHandler implements RuntimeContextCommand.Handler<Message> {
        @Override
        public void handle(CommandEvent event, Message message) {
            event.with().components("onConfirm").reply("confirm?");
        }

        @Button("Confirm")
        public void onConfirm(ComponentEvent event) {
            event.reply("confirmed");
        }
    }

    public static class FailingHandler implements Handler {
        @Override
        public void handle(CommandEvent event, List<Object> arguments) {
            throw new IllegalStateException("broken");
        }
    }

    public static class PageHandler implements Handler {
        @Override
        public void handle(CommandEvent event, List<Object> arguments) {
            event.keyValueStore().put("page", 2);
            event.with().components(Component.button(TestController.class, "onPage")).reply("first");
        }
    }

    public static class VersionCompletion implements RuntimeCommand.AutoCompleteHandler {
        @Override
        public void handle(AutoCompleteEvent event) {
            event.replyChoice("1.2", "1.2");
        }
    }

    public static class QuoteHandler implements RuntimeContextCommand.Handler<Message> {
        @Override
        public void handle(CommandEvent event, Message target) {
            event.reply("> " + target.getContentRaw());
        }
    }

    public static class GreetHandler implements RuntimeContextCommand.Handler<Member> {
        @Override
        public void handle(CommandEvent event, Member target) {
            event.reply("Hi " + target.getEffectiveName());
        }
    }

    @RuntimeInteraction
    @Bundle("runtime")
    public static class TagController {

        private int executions;

        @Command("show")
        public void onShow(CommandEvent event, @Param(name = "user",
                value = "The user to mention",
                optional = true) Optional<String> user) {
            executions++;
            event.with().components("onConfirm").reply(user.map(it -> executions + " " + it).orElse(String.valueOf(executions)));
        }

        @Command(value = "Quote message", type = net.dv8tion.jda.api.interactions.commands.Command.Type.MESSAGE)
        public void onQuote(CommandEvent event, Message message) {
            event.reply("> " + message.getContentRaw());
        }

        @AutoComplete("onShow")
        public void onUserComplete(AutoCompleteEvent event) {
            event.replyChoice("Kaktushose", "Kaktushose");
        }

        @Button("Confirm")
        public void onConfirm(ComponentEvent event) {
            event.reply("confirmed");
        }

        @Command("admin delete")
        public void onDelete(CommandEvent event) {
            event.reply("deleted");
        }
    }

    @Interaction
    public static class TestController {

        @Command("fixed")
        public void fixed(CommandEvent event) {
            event.reply("fixed");
        }

        @Command("group sub")
        public void sub(CommandEvent event) {
            event.reply("sub");
        }

        @Button("Next page")
        public void onPage(ComponentEvent event) {
            event.reply(String.valueOf(event.keyValueStore().get("page", Integer.class).orElseThrow()));
        }
    }
}
