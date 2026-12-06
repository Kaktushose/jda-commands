# Runtime Commands
!!! warning
    Runtime commands are an <io.github.kaktushose.jdac.annotations.UnstableApi>. They might change in a minor release.

Some commands aren't known when your bot starts. Let's say a guild admin can turn a stored text snippet into its own
command, like `/rules` or `/docs install`. You can't annotate these commands, because their names only exist at runtime.
Instead, you register them while your bot is running.

A runtime command is still executed by a normal method of an [interaction controller](../overview.md). This means type
adapting, [middlewares](../../middlewares/overview.md), components, the reply API and the <ErrorMessageFactory> work
exactly like for every other command.

## Dynamic Commands
First, you need a method that executes the command. Annotate it with `@Command(dynamic = true)`. You declare the
parameters like for every other command, they become the options of the command. The command type is also read from
the annotation, so a dynamic method can define a slash command or a context command.

```java
@Interaction
public class TagCommand {

    private final TagData tags;

    @Inject
    public TagCommand(TagData tags) {
        this.tags = tags;
    }

    @Command(dynamic = true)
    public void onTag(CommandEvent event, @Param("The user to mention") Optional<User> user) {
        Tag tag = tags.byName(event.getGuild(), event.jdaEvent().getFullCommandName());
        event.with().components("onDelete").reply(user.map(it -> it.getAsMention() + " ").orElse("") + tag.content());
    }

    @Button("Delete")
    public void onDelete(ComponentEvent event) {
        event.jdaEvent().getMessage().delete().queue();
    }
}
```

A dynamic command doesn't get registered at startup. Leave its name and description empty, you pass them when you
register the command. The value of <io.github.kaktushose.jdac.annotations.interactions.Interaction> isn't applied to
dynamic commands.

!!! tip
    One method can execute many runtime commands. If your method needs the data that belongs to a command, look it up
    by the name of the invoked command, as `onTag` does above.

## Registering Commands
You register runtime commands through a <CommandSession>, which you open at the <CommandRegistry>. Get the registry
with <JDACommands#commands()> or inject it like the other [framework components](../../di.md).

A <CommandSpec> defines a slash command by its name and description. It references the method that executes the
command with a <CommandTarget>:

```java
CommandTarget target = CommandTarget.of(TagCommand.class, "onTag");
try (CommandSession session = jdaCommands.commands().session()) {
    session.register(Set.of(guild.getIdLong()), new CommandSpec(tag.name(), tag.description(), target));
}
```

When the session is closed, JDA-Commands sends the commands of the guild to Discord. You can read more about this in
[Updating Commands](#updating-commands).

The name of a <CommandSpec> may only contain lowercase letters, digits, `-` and `_`. Separate sub command labels with a
single space.

!!! warning "Registration Errors"
    Registering throws an <InvalidDeclarationException> or a
    <io.github.kaktushose.jdac.exceptions.ConfigurationException> if

    - Discord wouldn't accept the command, for example because of an invalid name or too many options
    - the name of a <CommandSpec> breaks the rule above
    - the specs don't share one root name, or the root spec is used more than once or without sub commands
    - a command built as <net.dv8tion.jda.api.interactions.commands.build.CommandData> with sub commands gets a single
      target, or the targets don't match its sub commands
    - the target isn't a dynamic command method or has another command type than the registered command
    - the target of a command built as <net.dv8tion.jda.api.interactions.commands.build.CommandData> declares options
    - no type adapter exists for one of the option types
    - a command defined in code with the same name exists
    - a runtime command with the same name is already registered for one of the guilds or in the other <CommandScope>
    - the guild or the global commands already reach the number of commands Discord allows

### Sub Commands
Just like the name of an annotated command, the name of a <CommandSpec> can define sub commands and sub command groups.
All specs you register together form one command, so they must share the same root name. Use
`CommandSpec.root(name, description)` to set the description of the root command:

```java
CommandTarget target = CommandTarget.of(TagCommand.class, "onTag");
try (CommandSession session = jdaCommands.commands().session()) {
    session.register(Set.of(guild.getIdLong()),
            CommandSpec.root("docs", "The documentation"),
            new CommandSpec("docs install", "How to install", target),
            new CommandSpec("docs setup linux", "Setup on Linux", target));
}
```

### Options Only Known at Runtime
Sometimes even the options are only known at runtime, for example for a form a guild admin builds. In that case, build
the command as JDA <net.dv8tion.jda.api.interactions.commands.build.CommandData>. Your method then only takes a
<io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent> and reads the options with
<io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent#option(String, Class)>:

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
session.register(guilds, data, CommandTarget.of(FormCommand.class, "onForm"));
```

`option` uses the registered type adapters. If a value can't be adapted, JDA-Commands sends the usual error message
and ends the execution of your method.

!!! warning
    Call `option` on the thread that executes your method and don't catch the exception that ends it.

If your command has sub commands, you need a <CommandTarget> for each of them, mapped by their full name:

```java
SlashCommandData data = Commands.slash("form", "Fill the form")
        .addSubcommands(new SubcommandData("submit", "Submit the form"), new SubcommandData("reset", "Reset the form"));
session.register(guilds, data, Map.of(
        "form submit", CommandTarget.of(FormCommand.class, "onSubmit"),
        "form reset", CommandTarget.of(FormCommand.class, "onReset")
));
```

!!! note
    The <net.dv8tion.jda.api.interactions.commands.build.CommandData> is sent to Discord as you built it. The
    <io.github.kaktushose.jdac.annotations.interactions.CommandConfig> of your method isn't applied, so set contexts,
    integration types and default permissions on the data yourself.

### Context Commands
You register user and message context commands as <net.dv8tion.jda.api.interactions.commands.build.CommandData> as
well. Their method takes the target as usual:

```java
@Command(type = Command.Type.MESSAGE, dynamic = true)
public void onQuote(CommandEvent event, Message message) {
    event.reply("> " + message.getContentRaw());
}
```
```java
session.register(Set.of(guild.getIdLong()), Commands.message("Quote message"),
        CommandTarget.of(QuoteCommand.class, "onQuote"));
```

## Guild Commands
If you pass guild ids, the command is registered as a guild command for exactly these guilds. If you pass an empty set,
it is registered as a global command. The <CommandScope> of a
[CommandConfig][[io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition.CommandConfig]] is
ignored for runtime commands.

Guild commands are stored per guild, so each guild can have its own command with the same name. You unregister a
command by its root name. This removes all its sub commands and the context commands of that name.

- <CommandSession#unregister(long, String)> unregisters a command for one guild. It stays registered for its other
  guilds.
- <CommandSession#unregister(String)> unregisters a global command.

To check whether a root name is already used, call <CommandRegistry#isTaken(Long, String)>.
<CommandRegistry#entries()> lists all commands, the ones defined in code and the ones registered at runtime.

## Updating Commands
Registering and unregistering doesn't update the commands at Discord right away. Discord limits how often the commands
of a guild can be created. That's why a <CommandSession> records which guilds you changed and updates each of them only
once. When you close it, it sends one update for every guild you changed and one for the global commands if you changed
them:

```java
try (CommandSession session = jdaCommands.commands().session()) {
    session.register(Set.of(guildA, guildB), new CommandSpec("karma", "Shows the karma", target));
    session.register(Set.of(), new CommandSpec("docs install", "How to install", docs));
    session.unregister(guildC, "honor");
}
```

If you keep a session open for longer, call <CommandSession#flush()> to send the changes without closing it. If you
write code that only registers commands, let it take a <CommandSession>. The caller then decides when the commands are
sent.

!!! note
    A session is meant to be used by one thread.

??? tip "Unregistered Commands"
    Until the commands are updated, users can still execute an unregistered command. JDA-Commands will then reply
    with the <ErrorMessageFactory#getTimedOutComponentMessage(GenericInteractionCreateEvent)>.

### Waiting for Updates
JDA-Commands builds and sends command updates on a separate thread, one after another in the order you requested them.
Whether your call waits for them depends on where you make it:

- Inside an interaction, for example in a command method, <CommandSession#flush()> and closing the session wait until
  Discord answered. If an update fails, the exception is thrown and handled like every other error of your method.
  Discord rate limits command updates, so waiting can take longer than the three seconds an interaction has to be
  acknowledged. Defer the reply before you update commands.
- Everywhere else, for example in a scheduled task, they return at once. Failed updates are logged.

In this example, the <CommandRegistry> is [injected](../../di.md) as `commands`:

```java
@Command("tag create")
public void onCreate(CommandEvent event, String name, String content) {
    event.deferReply();
    tags.save(event.getGuild(), name, content);
    try (CommandSession session = commands.session()) {
        session.register(Set.of(event.getGuild().getIdLong()), new CommandSpec(name, "Shows the tag", target));
    }
    event.reply("The command is ready");
}
```

Guilds that aren't cached yet aren't updated right away, the next <JDACommands#updateGuildCommands()> updates them.

### Update Methods
You can also update commands yourself. These methods wait for Discord under the same rule as a session:

- <JDACommands#updateGuildCommands()> updates every guild that wasn't cached yet when a session sent its changes. If you
  have commands defined in code with <CommandScope#GUILD>, it updates every cached guild instead, because the
  <io.github.kaktushose.jdac.scope.GuildScopeProvider> may assign them to other guilds than before.
- <JDACommands#updateGuildCommands(Collection)> updates the given guilds.
- <JDACommands#updateGlobalCommands()> updates the global commands.

## Auto Complete
[Auto complete](slash.md#auto-complete) works like for annotated commands. You can reference the command by the name
of its method, for example `@AutoComplete("onTag")`, or by the name you register it with.

!!! note
    If you build a command as <net.dv8tion.jda.api.interactions.commands.build.CommandData>, call
    `setAutoComplete(true)` on its options yourself. The data is sent as you built it.

At startup, JDA-Commands warns you about auto complete rules that match no command. Rules declared in a class with a
dynamic command are skipped, because they can refer to names you only register at runtime. To avoid the warning,
reference a runtime command by its method name or declare its auto complete in the class of its method.

## Localization
Runtime commands are [localized](localization.md) like annotated commands, using the <Bundle> of the class that declares
the method. Keep in mind that the localization keys contain the name you passed at registration, for example
`docs-install-description`.
