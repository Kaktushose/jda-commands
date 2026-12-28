package io.github.kaktushose.jdac.testing;

import io.github.kaktushose.jdac.JDACommands;
import io.github.kaktushose.jdac.annotations.constraints.Max;
import io.github.kaktushose.jdac.annotations.constraints.Min;
import io.github.kaktushose.jdac.annotations.i18n.Bundle;
import io.github.kaktushose.jdac.annotations.interactions.AutoComplete;
import io.github.kaktushose.jdac.annotations.interactions.Button;
import io.github.kaktushose.jdac.annotations.interactions.Command;
import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.annotations.interactions.Interaction;
import io.github.kaktushose.jdac.annotations.interactions.Param;
import io.github.kaktushose.jdac.definitions.interactions.CommandRegistry;
import io.github.kaktushose.jdac.definitions.interactions.CommandSession;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandSpec;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandTarget;
import io.github.kaktushose.jdac.dispatching.events.interactions.AutoCompleteEvent;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.dispatching.events.interactions.ComponentEvent;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.property.JDACIntrospection;
import io.github.kaktushose.jdac.property.JDACProperty;
import io.github.kaktushose.jdac.testing.invocation.commands.SlashCommandInvocation.Option;
import io.github.kaktushose.jdac.testing.reply.MessageEventReply;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.Component.Type;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.interactions.DiscordLocale;
import net.dv8tion.jda.api.interactions.IntegrationType;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.requests.restaction.CommandListUpdateAction;
import net.dv8tion.jda.api.utils.cache.SnowflakeCacheView;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RuntimeCommandTest {

    private static TestScenario scenario;
    private static CommandRegistry registry;
    private static CommandSession commands;

    @BeforeAll
    static void init() {
        scenario = TestScenario.create(TestController.class);
        registry = scenario.jdaCommands().commands();
        TestController.sent = () -> scenario.commands();
        commands = registry.session();
    }

    @AfterEach
    void cleanup() {
        for (String root : List.of("install", "tag", "docs", "help", "flag", "raw", "quote", "Quote", "Greet", "limit", "blocked")) {
            commands.unregister(root);
        }
    }

    private static CommandSpec spec(String name, String method) {
        return new CommandSpec(name, "Install the plugin", TestController.class, method);
    }

    private static CommandTarget target(String method) {
        return new CommandTarget(TestController.class, method);
    }

    @Test
    void specTest() {
        commands.register(null, spec("install", "onEcho"));

        assertEquals("1.2", scenario.slash("install").option("version", Option.string("1.2")).invoke().content());
        assertEquals("null", scenario.slash("install").invoke().content());
    }

    @Test
    void primitiveOptionTest() {
        commands.register(null, spec("install", "onCount"));

        assertEquals("Long", scenario.slash("install").option("count", Option.integer(5)).invoke().content());
    }

    @Test
    void constraintTest() {
        commands.register(null, spec("limit", "onCount"));

        registry.updateGlobalCommands();

        DataObject option = scenario.command("limit").orElseThrow().toData().getArray("options").getObject(0);
        assertEquals(1, option.getLong("min_value"));
        assertEquals(10, option.getLong("max_value"));
    }

    @Test
    void groupTest() {
        commands.register(null,
                CommandSpec.root("docs", "The documentation"),
                spec("docs install", "onName"),
                spec("docs setup linux", "onName"));

        registry.updateGlobalCommands();

        assertEquals("docs install", scenario.slash("docs install").invoke().content());
        assertEquals("docs setup linux", scenario.slash("docs setup linux").invoke().content());
        assertEquals("The documentation", scenario.command("docs").orElseThrow().getDescription());
    }

    @Test
    void invalidSpecTest() {
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, spec("install", "onOk"), spec("other", "onOk")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, CommandSpec.root("install", "Root")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, CommandSpec.root("install", "Root"), spec("install", "onOk")));
        assertThrows(InvalidDeclarationException.class,
                () -> commands.register(null, CommandSpec.root("docs", "Root"), CommandSpec.root("docs", "Root"), spec("docs a", "onOk")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, spec("install a b c", "onOk")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, new CommandSpec("install", "", TestController.class, "onOk")));
        assertThrows(ConfigurationException.class, () -> commands.register(null, spec("install a", "onOk"), spec("install a", "onName")));
        assertFalse(registry.isTaken(null, "install"));
        assertFalse(registry.isTaken(null, "docs"));
    }

    @Test
    void leafWithSubcommandTest() {
        assertThrows(ConfigurationException.class, () -> commands.register(null, spec("install", "onOk"), spec("install a", "onName")));
        assertThrows(ConfigurationException.class, () -> commands.register(null, spec("install a", "onName"), spec("install", "onOk")));
        assertFalse(registry.isTaken(null, "install"));
    }

    @Test
    void rootAutoCompleteTest() {
        commands.register(null, spec("help search", "onTopic"));

        registry.updateGlobalCommands();

        SlashCommandData help = scenario.command("help").orElseThrow();
        assertTrue(help.getSubcommands().getFirst().getOptions().getFirst().isAutoComplete());
        assertEquals("linux", scenario.autoComplete("help search", "topic").invoke().getFirst().getAsString());
    }

    @Test
    void rootAutoCompleteWithoutChoicesTypeTest() {
        commands.register(null, spec("flag", "onFlag"));

        assertEquals("true", scenario.slash("flag").option("flag", Option.bool(true)).invoke().content());
    }

    @Test
    void invalidTargetTest() {
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, spec("install", "fixed")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, spec("install", "missing")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, spec("install", "onQuote")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, Commands.user("Quote"), target("onQuote")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, Commands.slash("raw", "Raw"), target("onEcho")));
        assertFalse(registry.isTaken(null, "install"));
    }

    @Test
    void commandDataTest() {
        SlashCommandData data = Commands.slash("raw", "Raw").addOption(OptionType.STRING, "value", "A value", false, true);
        commands.register(null, data, target("onRaw"));

        assertEquals("hello", scenario.slash("raw").option("value", Option.string("hello")).invoke().content());
        assertEquals("1.2", scenario.autoComplete("raw", "value").invoke().getFirst().getAsString());
    }

    @Test
    void eventOptionTest() {
        commands.register(null, Commands.slash("raw", "Raw").addOption(OptionType.INTEGER, "age", "The age"), target("onAge"));

        assertEquals("Integer 5 5", scenario.slash("raw").option("age", Option.integer(5)).invoke().content());
        assertEquals("missing", scenario.slash("raw").invoke().content());
    }

    @Test
    void eventOptionFailureTest() {
        commands.register(null, Commands.slash("raw", "Raw").addOption(OptionType.USER, "member", "A member"), target("onMember"));

        MessageEventReply reply = scenario.slash("raw").option("member", Option.user(mock(User.class))).invoke();

        String text = reply.topLevelComponents().getFirst().asContainer().getComponents().stream()
                .filter(component -> component.getType() == Type.TEXT_DISPLAY)
                .map(component -> component.asTextDisplay().getContent())
                .collect(Collectors.joining("\n"));
        assertTrue(text.contains("Invalid Arguments"), text);
        assertTrue(text.contains("**/raw** __member__"), text);
        assertTrue(text.contains("Member"), text);
        assertFalse(text.contains("Interaction Execution Failed"), text);
    }

    @Test
    void eventOptionWithoutPathTest() {
        commands.register(null, Commands.slash("raw", "Raw").addOption(OptionType.STRING, "age", "The age"), target("onAge"));

        String text = scenario.slash("raw").option("age", Option.string("old")).invoke().topLevelComponents().getFirst()
                .asContainer().getComponents().stream()
                .filter(component -> component.getType() == Type.TEXT_DISPLAY)
                .map(component -> component.asTextDisplay().getContent())
                .collect(Collectors.joining("\n"));
        assertTrue(text.contains("ConfigurationException"), text);
    }

    @Test
    void annotatedEventOptionTest() {
        assertEquals("hello", scenario.slash("echo").option("text", Option.string("hello")).invoke().content());
    }

    @Test
    void commandDataSubcommandTest() {
        SlashCommandData data = Commands.slash("raw", "Raw").addSubcommands(new SubcommandData("a", "A"), new SubcommandData("b", "B"));

        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, data, target("onName")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, data, Map.of("raw a", target("onName"))));
        commands.register(null, data, Map.of("raw a", target("onName"), "raw b", target("onOk")));

        assertEquals("raw a", scenario.slash("raw a").invoke().content());
        assertEquals("ok", scenario.slash("raw b").invoke().content());
    }

    @Test
    void contextCommandTest() {
        Message message = mock(Message.class);
        Member member = mock(Member.class);
        when(message.getContentRaw()).thenReturn("Hello");
        when(member.getEffectiveName()).thenReturn("Kaktushose");
        commands.register(null, Commands.message("Quote"), target("onQuote"));
        commands.register(Set.of(10L), Commands.user("Greet"), target("onGreet"));

        assertEquals("> Hello", scenario.context("Quote", message).invoke().content());
        assertEquals("Hi Kaktushose", scenario.context("Greet", member).guild(guild(10L, new ArrayList<>())).invoke().content());
    }

    @Test
    void sameNameDifferentTypeTest() {
        Message message = mock(Message.class);
        when(message.getContentRaw()).thenReturn("Hello");
        commands.register(null, spec("quote", "onOk"));
        commands.register(null, Commands.message("quote"), target("onQuote"));

        assertEquals("ok", scenario.slash("quote").invoke().content());
        assertEquals("> Hello", scenario.context("quote", message).invoke().content());
        assertTrue(commands.unregisterGlobal("quote"));
        assertFalse(registry.isTaken(null, "quote"));
    }

    @Test
    void annotatedContextTypeTest() {
        Message message = mock(Message.class);
        when(message.getContentRaw()).thenReturn("Hello");
        User user = mock(User.class);
        when(user.getName()).thenReturn("Kaktushose");

        assertEquals("message Hello", scenario.context("Same", message).invoke().content());
        assertEquals("user Kaktushose", scenario.context("Same", user).invoke().content());
    }

    @Test
    void sameNameInGuildsTest() {
        commands.register(Set.of(10L), spec("install", "onOk"));
        commands.register(Set.of(11L), spec("install", "onFail"));

        assertEquals("ok", scenario.slash("install").guild(guild(10L, new ArrayList<>())).invoke().content());
        assertEquals(Type.CONTAINER, scenario.slash("install").guild(guild(11L, new ArrayList<>())).invoke().topLevelComponents().getFirst().getType());
    }

    @Test
    void unregisterGuildTest() {
        commands.register(Set.of(10L, 11L), spec("install", "onOk"));

        assertTrue(commands.unregister(10L, "install"));
        assertFalse(commands.unregister(10L, "install"));

        assertEquals("ok", scenario.slash("install").guild(guild(11L, new ArrayList<>())).invoke().content());
        assertUnknown(scenario.slash("install").guild(guild(10L, new ArrayList<>())).invoke());
    }

    @Test
    void unregisterEverywhereTest() {
        commands.register(Set.of(10L, 11L), spec("install", "onOk"));
        commands.register(null, spec("help", "onOk"));

        assertTrue(commands.unregister("install"));
        assertFalse(commands.unregister("install"));
        assertTrue(commands.unregister("help"));

        assertUnknown(scenario.slash("install").guild(guild(10L, new ArrayList<>())).invoke());
        assertUnknown(scenario.slash("install").guild(guild(11L, new ArrayList<>())).invoke());
        assertUnknown(scenario.slash("help").invoke());
    }

    @Test
    void unregisterGlobalKeepsGuildsTest() {
        commands.register(Set.of(10L), spec("install", "onOk"));

        assertFalse(commands.unregisterGlobal("install"));

        assertEquals("ok", scenario.slash("install").guild(guild(10L, new ArrayList<>())).invoke().content());
    }

    @Test
    void emptyGuildsTest() {
        commands.register(Set.of(), spec("install", "onOk"));

        assertFalse(registry.isTaken(null, "install"));
        assertFalse(registry.isTaken(10L, "install"));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(Set.of(), spec("install", "onMissing")));
    }

    @Test
    void rootSpecWithSubcommandNameTest() {
        assertThrows(InvalidDeclarationException.class, () -> CommandSpec.root("docs install", "Root"));
    }

    @Test
    void unknownCommandTest() {
        commands.register(null, spec("install", "onOk"));

        assertTrue(commands.unregisterGlobal("install"));

        assertUnknown(scenario.slash("install").invoke());
    }

    @Test
    void handlerExceptionTest() {
        commands.register(null, spec("install", "onFail"));

        assertEquals(Type.CONTAINER, scenario.slash("install").invoke().topLevelComponents().getFirst().getType());
    }

    @Test
    void nameClashTest() {
        commands.register(Set.of(10L), spec("install", "onOk"));

        assertThrows(ConfigurationException.class, () -> commands.register(Set.of(10L, 11L), spec("install", "onOk")));
        assertThrows(ConfigurationException.class, () -> commands.register(null, spec("install", "onOk")));
        assertThrows(ConfigurationException.class, () -> commands.register(null, spec("fixed", "onOk")));
        assertThrows(ConfigurationException.class, () -> commands.register(null, spec("group", "onOk")));
        assertUnknown(scenario.slash("install").guild(guild(11L, new ArrayList<>())).invoke());
        assertEquals("fixed", scenario.slash("fixed").invoke().content());
    }

    @Test
    void globalBeforeGuildClashTest() {
        commands.register(null, spec("install", "onOk"));

        assertThrows(ConfigurationException.class, () -> commands.register(Set.of(10L), spec("install", "onOk")));
    }

    @Test
    void registryTest() {
        commands.register(Set.of(10L, 11L), spec("install", "onOk"));

        assertTrue(registry.isTaken(10L, "install"));
        assertFalse(registry.isTaken(12L, "install"));
        assertFalse(registry.isTaken(null, "install"));
        assertTrue(registry.isTaken(null, "group"));
        assertEquals(List.of("onOk"), registry.entries().stream()
                .filter(entry -> entry.name().equals("install"))
                .map(entry -> entry.definition().methodDescription().name())
                .toList());
        assertEquals("ok", scenario.slash("install").guild(guild(10L, new ArrayList<>())).invoke().content());
    }

    @Test
    void optionsFromMethodTest() {
        commands.register(null, new CommandSpec("tag", "Shows the tag", TestController.class, "onShow"));

        assertEquals("Kaktushose", scenario.slash("tag").option("user", Option.string("Kaktushose")).invoke().content());
        assertEquals("nobody", scenario.slash("tag").invoke().content());
        assertEquals("Kaktushose", scenario.autoComplete("tag", "user").invoke().getFirst().getAsString());
    }

    @Test
    void localizationTest() {
        commands.register(Set.of(10L), CommandSpec.root("tag", "Tags"), new CommandSpec("tag show", "Shows the tag", TestController.class, "onShow"));
        commands.register(Set.of(11L), CommandSpec.root("tag", "Tags"), new CommandSpec("tag show", "Shows the tag", TestController.class, "onShow"));
        List<CommandData> sent = new ArrayList<>();

        registry.updateGuildCommands(List.of(guild(10L, sent)));

        DataObject show = sent.getFirst().toData().getArray("options")
                .stream(DataArray::getObject)
                .filter(option -> option.getString("name").equals("show"))
                .findFirst()
                .orElseThrow();
        assertEquals("Shows the localized tag", show.getObject("description_localizations").getString(DiscordLocale.ENGLISH_US.getLocale()));
    }

    @Test
    void targetClassComponentTest() {
        commands.register(null, spec("install", "onAsk"));

        MessageEventReply reply = scenario.slash("install").invoke();

        assertEquals("confirmed", reply.button("onConfirm").invoke().content());
    }

    @Test
    void keyValueStoreTest() {
        commands.register(null, spec("install", "onPaged"));

        MessageEventReply reply = scenario.slash("install").invoke();

        assertEquals("2", reply.button("onPage").invoke().content());
    }

    @Test
    void guildCommandUpdateTest() {
        commands.register(Set.of(10L), spec("install", "onOk"));
        List<CommandData> first = new ArrayList<>();
        List<CommandData> second = new ArrayList<>();

        registry.updateGuildCommands(List.of(guild(10L, first), guild(11L, second)));

        assertEquals(List.of("install"), names(first));
        assertTrue(second.isEmpty());
    }

    @Test
    void sessionUpdatesEachChangedGuildOnceTest() {
        Bot bot = bot();
        bot.setup().register(Set.of(10L), spec("tag", "onOk"));

        try (CommandSession session = bot.jdac().commands().session()) {
            session.register(Set.of(10L, 11L), spec("install", "onOk"));
            session.register(Set.of(10L), spec("docs", "onOk"));
            assertTrue(session.unregister(10L, "tag"));
        }

        verify(bot.ten(), times(1)).updateCommands();
        verify(bot.eleven(), times(1)).updateCommands();
        verify(bot.jda(), times(1)).updateCommands();
        assertEquals(Set.of("install", "docs"), Set.copyOf(names(bot.sentTen())));
        assertEquals(List.of("install"), names(bot.sentEleven()));
    }

    @Test
    void sessionWithoutChangesSendsNothingTest() {
        Bot bot = bot();

        try (CommandSession session = bot.jdac().commands().session()) {
            assertFalse(session.unregister(10L, "install"));
        }

        verify(bot.ten(), never()).updateCommands();
        verify(bot.eleven(), never()).updateCommands();
        verify(bot.jda(), times(1)).updateCommands();
    }

    @Test
    void sessionUpdatesGlobalCommandsTest() {
        Bot bot = bot();

        try (CommandSession session = bot.jdac().commands().session()) {
            session.register(null, spec("install", "onOk"));
        }

        verify(bot.jda(), times(2)).updateCommands();
        verify(bot.ten(), never()).updateCommands();
        verify(bot.eleven(), never()).updateCommands();
    }

    @Test
    void failedRegisterIsNotRecordedTest() {
        Bot bot = bot();

        bot.setup().register(Set.of(10L), spec("install", "onOk"));

        try (CommandSession session = bot.jdac().commands().session()) {
            assertThrows(InvalidDeclarationException.class, () -> session.register(Set.of(11L), spec("docs", "missing")));
            assertThrows(ConfigurationException.class, () -> session.register(Set.of(10L, 11L), spec("install", "onOk")));
        }

        verify(bot.ten(), never()).updateCommands();
        verify(bot.eleven(), never()).updateCommands();
    }

    @Test
    void closedSessionTest() {
        Bot bot = bot();
        CommandSession session = bot.jdac().commands().session();
        session.register(Set.of(10L), spec("install", "onOk"));

        session.close();
        session.close();

        verify(bot.ten(), times(1)).updateCommands();
        assertThrows(IllegalStateException.class, () -> session.register(Set.of(11L), spec("docs", "onOk")));
        assertThrows(IllegalStateException.class, () -> session.unregister(10L, "install"));
        assertThrows(IllegalStateException.class, session::flush);
    }

    @Test
    void sessionFlushTest() {
        Bot bot = bot();

        try (CommandSession session = bot.jdac().commands().session()) {
            session.register(Set.of(10L), spec("install", "onOk"));
            session.flush();
            verify(bot.ten(), times(1)).updateCommands();

            session.register(Set.of(11L), spec("install", "onOk"));
        }

        verify(bot.ten(), times(1)).updateCommands();
        verify(bot.eleven(), times(1)).updateCommands();
    }

    @Test
    void sessionChangesAreNotSentAgainTest() {
        Bot bot = bot();
        try (CommandSession session = bot.jdac().commands().session()) {
            session.register(Set.of(10L), spec("install", "onOk"));
        }

        bot.jdac().commands().updateGuildCommands();

        verify(bot.ten(), times(1)).updateCommands();
    }

    @Test
    void uncachedGuildIsUpdatedLaterTest() {
        Bot bot = bot();
        try (CommandSession session = bot.jdac().commands().session()) {
            session.register(Set.of(12L), spec("install", "onOk"));
        }

        List<CommandData> sent = new ArrayList<>();
        Guild twelve = guild(12L, sent);
        when(bot.cache().getElementById(12L)).thenReturn(twelve);
        bot.jdac().commands().updateGuildCommands();
        bot.jdac().commands().updateGuildCommands();

        assertEquals(List.of("install"), names(sent));
        verify(twelve, times(1)).updateCommands();
    }

    @Test
    void explicitUpdateClearsPostponedGuildTest() {
        Bot bot = bot();
        try (CommandSession session = bot.jdac().commands().session()) {
            session.register(Set.of(12L), spec("install", "onOk"));
        }

        Guild twelve = guild(12L, new ArrayList<>());
        when(bot.cache().getElementById(12L)).thenReturn(twelve);
        bot.jdac().commands().updateGuildCommands(List.of(twelve));
        bot.jdac().commands().updateGuildCommands();

        verify(twelve, times(1)).updateCommands();
    }

    @Test
    void invalidSpecNameTest() {
        for (String name : List.of("Upper", "docs Install", "docs  install", "docs !!!", "docs install ", "dócs")) {
            assertThrows(InvalidDeclarationException.class, () -> commands.register(null, spec(name, "onOk")), name);
        }
        assertThrows(InvalidDeclarationException.class,
                () -> commands.register(null, CommandSpec.root("Docs", "Root"), spec("docs install", "onOk")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, spec("a".repeat(33), "onOk")));
        assertThrows(InvalidDeclarationException.class, () -> commands.register(null, spec("docs " + "a".repeat(33), "onOk")));
        commands.register(null, spec("install-now_2", "onOk"));
        assertTrue(registry.isTaken(null, "install-now_2"));
        commands.unregisterGlobal("install-now_2");
    }

    @Test
    void commandLimitTest() {
        Bot bot = bot();
        for (int i = 0; i < Commands.MAX_MESSAGE_COMMANDS; i++) {
            bot.setup().register(Set.of(10L), Commands.message("Quote " + i), target("onQuote"));
        }

        assertThrows(ConfigurationException.class,
                () -> bot.setup().register(Set.of(10L), Commands.message("Quote"), target("onQuote")));
        bot.setup().register(Set.of(11L), Commands.message("Quote"), target("onQuote"));
    }

    @Test
    void failedGuildUpdateDoesNotStopOthersTest() {
        Bot bot = bot();
        CommandListUpdateAction failing = mock(CommandListUpdateAction.class);
        when(failing.addCommands(anyCollection())).thenThrow(new IllegalArgumentException("too many commands"));
        when(bot.ten().updateCommands()).thenReturn(failing);

        bot.setup().register(Set.of(10L, 11L), spec("install", "onOk"));

        assertThrows(IllegalArgumentException.class, () -> bot.jdac().commands().updateGuildCommands(List.of(bot.ten(), bot.eleven())));

        assertEquals(List.of("install"), names(bot.sentEleven()));
    }

    @Test
    void globalCommandLimitTest() {
        Bot bot = bot();
        for (int i = 1; i < Commands.MAX_MESSAGE_COMMANDS; i++) {
            bot.setup().register(null, Commands.message("Quote " + i), target("onQuote"));
        }

        assertThrows(ConfigurationException.class,
                () -> bot.setup().register(null, Commands.message("Quote"), target("onQuote")));
    }

    @Test
    void failedGlobalUpdateDoesNotStopGuildsTest() {
        Bot bot = bot();
        when(bot.jda().updateCommands()).thenThrow(new IllegalArgumentException("too many commands"));
        CommandSession session = bot.jdac().commands().session();
        session.register(null, spec("install", "onOk"));
        session.register(Set.of(10L), spec("docs", "onOk"));

        assertThrows(IllegalArgumentException.class, session::close);

        assertEquals(List.of("docs"), names(bot.sentTen()));
    }

    @Test
    void staticGuildCommandsUpdateEveryGuildTest() {
        Bot bot = bot(builder -> builder.commandConfig(new CommandDefinition.CommandConfig(new InteractionContextType[0],
                new IntegrationType[0], CommandScope.GUILD, false, new Permission[0])));

        bot.jdac().commands().updateGuildCommands();

        verify(bot.ten(), times(1)).updateCommands();
        verify(bot.eleven(), times(1)).updateCommands();
    }

    @Test
    void refusedGuildRequestDoesNotStopOthersTest() {
        Bot bot = bot();
        IllegalStateException refused = new IllegalStateException("refused");
        CommandListUpdateAction tenAction = bot.ten().updateCommands();
        when(tenAction.submit()).thenReturn(CompletableFuture.failedFuture(refused));

        CommandSession session = bot.jdac().commands().session();
        session.register(Set.of(10L, 11L), spec("install", "onOk"));

        assertSame(refused, assertThrows(IllegalStateException.class, session::close));
        assertEquals(List.of("install"), names(bot.sentEleven()));
    }

    @Test
    void failedBuildDoesNotStopLaterUpdatesTest() {
        AtomicBoolean fail = new AtomicBoolean();
        Bot bot = bot(builder -> builder
                .commandConfig(new CommandDefinition.CommandConfig(new InteractionContextType[0], new IntegrationType[0],
                        CommandScope.GUILD, false, new Permission[0]))
                .configure(jdac -> jdac.guildScopeProvider(_ -> {
                    if (fail.get()) {
                        throw new IllegalStateException("provider failed");
                    }
                    return Set.of(10L);
                })));
        fail.set(true);

        assertThrows(IllegalStateException.class, () -> bot.jdac().commands().updateGuildCommands());
        bot.jdac().commands().updateGlobalCommands();

        verify(bot.jda(), times(2)).updateCommands();
    }

    @Test
    void updateAfterShutdownFailsTest() {
        Bot bot = bot();
        CommandSession session = bot.jdac().commands().session();
        session.register(Set.of(10L), spec("install", "onOk"));

        bot.jdac().shutdown();

        assertThrows(IllegalStateException.class, session::flush);
        assertThrows(IllegalStateException.class, () -> bot.jdac().commands().updateGlobalCommands());
        verify(bot.ten(), never()).updateCommands();
    }

    @Test
    void updateInsideCommandBlocksTest() {
        assertEquals("true", scenario.slash("refresh").invoke().content());
    }

    @Test
    void failedUpdateInsideCommandReachesErrorHandlingTest() {
        Bot bot = bot();
        CommandListUpdateAction refused = mock(CommandListUpdateAction.class);
        when(refused.addCommands(anyCollection())).thenReturn(refused);
        when(refused.submit()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("refused")));
        when(bot.jda().updateCommands()).thenReturn(refused);

        MessageEventReply reply = bot.scenario().slash("refresh").invoke();

        assertEquals(Type.CONTAINER, reply.topLevelComponents().getFirst().getType());
    }

    @Test
    void duplicateCommandsFailStartTest() {
        assertThrows(ConfigurationException.class, () -> TestScenario.create(DuplicateController.class));
    }

    private static Bot bot() {
        return bot(_ -> {});
    }

    @SuppressWarnings("unchecked")
    private static Bot bot(Consumer<TestScenario.Builder> configure) {
        JDA jda = mock(JDA.class);
        TestScenario.Builder builder = new TestScenario.Builder(jda, TestController.class);
        configure.accept(builder);
        TestScenario created = builder.create();
        JDACommands own = created.jdaCommands();
        List<CommandData> sentTen = new ArrayList<>();
        List<CommandData> sentEleven = new ArrayList<>();
        Guild ten = guild(10L, sentTen);
        Guild eleven = guild(11L, sentEleven);
        SnowflakeCacheView<Guild> cache = mock(SnowflakeCacheView.class);
        when(cache.stream()).then(_ -> Stream.of(ten, eleven));
        when(cache.getElementById(10L)).thenReturn(ten);
        when(cache.getElementById(11L)).thenReturn(eleven);
        when(jda.getGuildCache()).thenReturn(cache);
        return new Bot(jda, created, own, own.commands().session(), cache, ten, eleven, sentTen, sentEleven);
    }

    private static List<String> names(List<CommandData> commands) {
        return commands.stream().map(CommandData::getName).toList();
    }

    private record Bot(JDA jda, TestScenario scenario, JDACommands jdac, CommandSession setup, SnowflakeCacheView<Guild> cache, Guild ten, Guild eleven,
                       List<CommandData> sentTen, List<CommandData> sentEleven) { }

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
        when(action.submit()).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(action.addCommands(anyCollection())).then(invocation -> {
            sent.addAll(invocation.getArgument(0));
            return action;
        });
        return guild;
    }

    @Interaction
    public static class DuplicateController {

        @Command("twice")
        public void first(CommandEvent event) { }

        @Command("twice")
        public void second(CommandEvent event) { }
    }

    @Interaction
    @Bundle("runtime")
    public static class TestController {

        private static Supplier<List<CommandData>> sent = List::of;

        @Command("refresh")
        public void refresh(CommandEvent event) {
            try (CommandSession session = JDACIntrospection.scopedGet(JDACProperty.COMMAND_REGISTRY).session()) {
                session.register(null, new CommandSpec("blocked", "Registered inside a command", TestController.class, "onOk"));
                session.flush();
                event.reply(String.valueOf(sent.get().stream().anyMatch(command -> command.getName().equals("blocked"))));
            }
        }

        @Command("fixed")
        public void fixed(CommandEvent event) {
            event.reply("fixed");
        }

        @Command("echo")
        public void fixedOption(CommandEvent event, @Param(optional = true) String text) {
            event.reply(event.option("text", String.class).orElse("missing"));
        }

        @Command(dynamic = true)
        public void onMember(CommandEvent event) {
            event.deferReply();
            event.option("member", Member.class);
            event.reply("adapted");
        }

        @Command(dynamic = true)
        public void onAge(CommandEvent event) {
            event.reply(event.option("age", Integer.class)
                    .map(age -> age.getClass().getSimpleName() + " " + age + " " + event.option("age", int.class).orElseThrow())
                    .orElse("missing"));
        }

        @Command("group sub")
        public void sub(CommandEvent event) {
            event.reply("sub");
        }

        @Command(value = "Same", type = net.dv8tion.jda.api.interactions.commands.Command.Type.MESSAGE)
        public void onSameMessage(CommandEvent event, Message message) {
            event.reply("message " + message.getContentRaw());
        }

        @Command(value = "Same", type = net.dv8tion.jda.api.interactions.commands.Command.Type.USER)
        public void onSameUser(CommandEvent event, User user) {
            event.reply("user " + user.getName());
        }

        @Command(dynamic = true)
        public void onOk(CommandEvent event) {
            event.reply("ok");
        }

        @Command(dynamic = true)
        public void onFail(CommandEvent event) {
            throw new IllegalStateException("broken");
        }

        @Command(dynamic = true)
        public void onName(CommandEvent event) {
            event.reply(event.jdaEvent().getFullCommandName());
        }

        @Command(dynamic = true)
        public void onEcho(CommandEvent event, @Param(optional = true) String version) {
            event.reply(String.valueOf(version));
        }

        @Command(dynamic = true)
        public void onCount(CommandEvent event, @Min(1) @Max(10) long count) {
            event.reply(((Object) count).getClass().getSimpleName());
        }

        @Command(dynamic = true)
        public void onShow(CommandEvent event, @Param(name = "user", value = "The user to mention", optional = true) Optional<String> user) {
            event.reply(user.orElse("nobody"));
        }

        @AutoComplete("onShow")
        public void onUserComplete(AutoCompleteEvent event) {
            event.replyChoice("Kaktushose", "Kaktushose");
        }

        @Command(dynamic = true)
        public void onTopic(CommandEvent event, @Param(optional = true) String topic) {
            event.reply(String.valueOf(topic));
        }

        @AutoComplete(value = "help", options = "topic")
        public void onTopicComplete(AutoCompleteEvent event) {
            event.replyChoice("linux", "linux");
        }

        @Command(dynamic = true)
        public void onFlag(CommandEvent event, @Param(optional = true) Boolean flag) {
            event.reply(String.valueOf(flag));
        }

        @AutoComplete("flag")
        public void onFlagComplete(AutoCompleteEvent event) {
            event.replyChoice("true", "true");
        }

        @Command(dynamic = true)
        public void onRaw(CommandEvent event) {
            event.reply(event.jdaEvent().getOption("value").getAsString());
        }

        @AutoComplete(value = "onRaw", options = "value")
        public void onValueComplete(AutoCompleteEvent event) {
            event.replyChoice("1.2", "1.2");
        }

        @Command(type = net.dv8tion.jda.api.interactions.commands.Command.Type.MESSAGE, dynamic = true)
        public void onQuote(CommandEvent event, Message message) {
            event.reply("> " + message.getContentRaw());
        }

        @Command(type = net.dv8tion.jda.api.interactions.commands.Command.Type.USER, dynamic = true)
        public void onGreet(CommandEvent event, Member member) {
            event.reply("Hi " + member.getEffectiveName());
        }

        @Command(dynamic = true)
        public void onAsk(CommandEvent event) {
            event.with().components("onConfirm").reply("confirm?");
        }

        @Button("Confirm")
        public void onConfirm(ComponentEvent event) {
            event.reply("confirmed");
        }

        @Command(dynamic = true)
        public void onPaged(CommandEvent event) {
            event.keyValueStore().put("page", 2);
            event.with().components("onPage").reply("first");
        }

        @Button("Next page")
        public void onPage(ComponentEvent event) {
            event.reply(String.valueOf(event.keyValueStore().get("page", Integer.class).orElseThrow()));
        }
    }
}
