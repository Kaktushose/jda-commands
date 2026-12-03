# Runtime Commands
!!! warning
    Runtime commands are an <io.github.kaktushose.jdac.annotations.UnstableApi>. They might change in a minor release.

Some commands aren't known at startup, for example if a guild admin can turn a stored text snippet into its own
command. These commands can be registered at runtime.

A runtime command is executed by a normal method of an [interaction controller](../overview.md). Thus type adapting,
[middlewares](../../middlewares/overview.md), components, the reply API and the <ErrorMessageFactory> work the same way
as for every other command.

## Dynamic Commands
A method annotated with `@Command(dynamic = true)` defines a command whose name and description are only known at
runtime. It isn't registered at startup. Its parameters are declared like the ones of every other command, they become
the options of the command. The command type is read from the annotation as well, thus a dynamic method can define a
slash command or a context command.

```java
@Interaction
public class TagCommand {

    private final TagData tags;

    @Inject
    public TagCommand(TagData tags) {
        this.tags = tags;
    }

    @Command(dynamic = true)
    public void onTag(CommandEvent event, @Param(value = "The user to mention", optional = true) Optional<User> user) {
        Tag tag = tags.byName(event.getGuild(), event.jdaEvent().getFullCommandName());
        event.with().components("onDelete").reply(user.map(it -> it.getAsMention() + " ").orElse("") + tag.content());
    }

    @Button("Delete")
    public void onDelete(ComponentEvent event) {
        event.jdaEvent().getMessage().delete().queue();
    }
}
```

The name and the description of a dynamic command must be left empty, they are given when the command gets registered.
The value of <io.github.kaktushose.jdac.annotations.interactions.Interaction> isn't applied to dynamic commands. If a
command needs data of its registration, use the name of the command to look it up.

## Registering Commands
Runtime commands are registered with the <CommandRegistry>. Get it with <JDACommands#commands()> or inject it like the
other [framework components](../../di.md).

A <CommandSpec> defines a slash command by its name and description and references the method executing it with a
<CommandTarget>:

```java
CommandTarget target = CommandTarget.of(TagCommand.class, "onTag");
try (CommandSession session = jdaCommands.commands().session()) {
    session.register(Set.of(guild.getIdLong()), new CommandSpec(tag.name(), tag.description(), target));
}
```

Closing the session sends the commands of the guild to Discord, see [Updating Commands](#updating-commands).

Registering will throw an <InvalidDeclarationException> or a <io.github.kaktushose.jdac.exceptions.ConfigurationException> if

- Discord wouldn't accept the command, for example because of an invalid name or too many options
- a <CommandSpec> name contains anything but lowercase letters, digits, `-` and `_` in labels separated by single
  spaces
- the specs don't share one root name or the root spec is used more than once or without sub commands
- a command built as <net.dv8tion.jda.api.interactions.commands.build.CommandData> with sub commands gets a single
  target or the targets don't match its sub commands
- the target isn't a dynamic command method or has another command type than the registered command
- the target of a command built as <net.dv8tion.jda.api.interactions.commands.build.CommandData> declares options
- no type adapter exists for one of the option types
- a command defined in code with the same name exists
- a runtime command with the same name is already registered for one of the guilds or in the other <CommandScope>

### Sub Commands
The name of a <CommandSpec> can define sub commands and sub command groups, just like the name of an annotated command.
All specs registered together form one command and must share the same root name. `CommandSpec.root(name,
description)` sets the description of the root command:

```java
CommandTarget target = CommandTarget.of(TagCommand.class, "onTag");
jdaCommands.commands().register(Set.of(guild.getIdLong()),
        CommandSpec.root("docs", "The documentation"),
        new CommandSpec("docs install", "How to install", target),
        new CommandSpec("docs setup linux", "Setup on Linux", target));
```

### Options Only Known at Runtime
If the options themselves are only known at runtime, build the command as JDA
<net.dv8tion.jda.api.interactions.commands.build.CommandData>. The method executing it only takes a
<io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent> and reads the options with
<io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent#option(String, Class)>, which adapts the value
with the registered type adapters. If the value can't be adapted, the usual error message is sent and the execution of
the method ends. Call it on the thread executing the method and don't catch the exception that ends it.

```java
@Command(dynamic = true)
public void onForm(CommandEvent event) {
    Optional<Integer> age = event.option("age", Integer.class);
    event.reply("Age: " + age.map(String::valueOf).orElse("unknown"));
}
```
```java
SlashCommandData data = Commands.slash(form.name(), form.description());
form.fields().forEach(field -> data.addOption(field.type(), field.name(), field.description()));
jdaCommands.commands().register(guilds, data, CommandTarget.of(FormCommand.class, "onForm"));
```

Sub commands of such a command need a <CommandTarget> each, mapped by their full name. A command with sub commands
can't be registered with a single target:

```java
SlashCommandData data = Commands.slash("form", "Fill the form")
        .addSubcommands(new SubcommandData("submit", "Submit the form"), new SubcommandData("reset", "Reset the form"));
jdaCommands.commands().register(guilds, data, Map.of(
        "form submit", CommandTarget.of(FormCommand.class, "onSubmit"),
        "form reset", CommandTarget.of(FormCommand.class, "onReset")
));
```

The <net.dv8tion.jda.api.interactions.commands.build.CommandData> is sent to Discord as given. Set contexts, integration
types and default permissions on it, the <io.github.kaktushose.jdac.annotations.interactions.CommandConfig> of the
method isn't applied.

### Context Commands
User and message context commands are registered as <net.dv8tion.jda.api.interactions.commands.build.CommandData> as
well. Their method takes the target as usual:

```java
@Command(type = Command.Type.MESSAGE, dynamic = true)
public void onQuote(CommandEvent event, Message message) {
    event.reply("> " + message.getContentRaw());
}
```
```java
jdaCommands.commands().register(Set.of(guild.getIdLong()), Commands.message("Quote message"),
        CommandTarget.of(QuoteCommand.class, "onQuote"));
```

## Guild Commands
If you pass guild ids, the command will be registered as a guild command for exactly these guilds. Otherwise, the
command will be registered as a global command. The <CommandScope> of a
[CommandConfig][[io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition.CommandConfig]] is
ignored for runtime commands.

Guild commands are stored per guild. Thus, each guild can have its own command with the same name. Commands are
unregistered by their root name, which removes all their sub commands and the context commands of that name. You can
unregister a command for one guild with <CommandRegistry#unregister(long, String)>, the command stays registered for its
other guilds. Global commands are unregistered with <CommandRegistry#unregister(String)>.

<CommandRegistry#isTaken(Long, String)> checks whether a root name is already used, <CommandRegistry#entries()> lists
all commands, the ones defined in code and the ones registered at runtime.

## Updating Commands
Registering and unregistering doesn't update the commands at Discord right away. Discord limits how often the commands
of a guild can be created, thus JDA-Commands records which guilds changed and updates each changed guild once, when a
session is closed or an update method is called.

??? tip "Unregistered Commands"
    Until the commands are updated, users can still execute an unregistered command. JDA-Commands will then reply
    with the <ErrorMessageFactory#getTimedOutComponentMessage(GenericInteractionCreateEvent)>.

### Sessions
A <CommandSession> records its own changes. Closing it sends one update for every guild it changed and one for the
global commands if they changed. <CommandSession#flush()> sends the changes without closing the session.

```java
try (CommandSession session = jdaCommands.commands().session()) {
    session.register(Set.of(guildA, guildB), new CommandSpec("karma", "Shows the karma", target));
    session.register(Set.of(), new CommandSpec("docs install", "How to install", docs));
    session.unregister(guildC, "honor");
}
```

A session is meant to be used by one thread.

The <CommandRegistry> and the <CommandSession> both implement <CommandWriter>, thus code that registers commands can
take either and leave the update to the caller.

### Without a Session
Changes made directly at the <CommandRegistry> are recorded as well:

- <JDACommands#updateGuildCommands()> updates every guild whose runtime commands changed. If commands defined in code
  use <CommandScope#GUILD>, it updates every guild instead, because the
  <io.github.kaktushose.jdac.scope.GuildScopeProvider> may assign them to other guilds than before.
- <JDACommands#updateGuildCommands(Collection)> updates the given guilds.
- <JDACommands#updateGlobalCommands()> updates the global commands.

Guilds that aren't cached yet are updated by the next <JDACommands#updateGuildCommands()>.

## Auto Complete
[Auto complete](slash.md#auto-complete) works like for annotated commands. Reference the command by the name of its
method, for example `@AutoComplete("onTag")`, or by the name it gets registered with. Options of a command built as
<net.dv8tion.jda.api.interactions.commands.build.CommandData> need `setAutoComplete(true)`, because the data is sent as
given.

At startup, JDA-Commands warns about auto complete rules that match no command. Rules declared in a class with a dynamic
command are left out, because they can refer to names that are only registered at runtime. Reference a runtime command
by its method name, or declare its auto complete in the class of its method, to avoid the warning.

## Localization
Runtime commands are [localized](localization.md) like annotated commands, the <Bundle> of the class declaring the
method is used. Keep in mind that the localization keys contain the name passed at registration, for example
`docs-install-description`.
