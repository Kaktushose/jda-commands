# Runtime Commands
!!! warning
    Runtime commands are an <io.github.kaktushose.jdac.annotations.UnstableApi>. They might change in a minor release.

Some commands aren't known at startup, for example if a guild admin can turn a stored text snippet into its own
command. These commands can be registered at runtime.

JDA-Commands will execute runtime commands like annotated commands, thus type adapting,
[middlewares](../../middlewares/overview.md) and the <ErrorMessageFactory> work the same way.

## Runtime Interactions
The easiest way is to register a class annotated with
<io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction>. It is declared just like an
[interaction controller](../overview.md), but it isn't registered at startup. The name passed at registration is used
like the value of <io.github.kaktushose.jdac.annotations.interactions.Interaction>, thus its methods can define sub
commands and sub command groups. It can also define [context commands](context.md), whose names aren't affected by the
name passed at registration.

```java
@RuntimeInteraction
public class TagCommand {

    private final TagData tags;

    @Inject
    public TagCommand(TagData tags) {
        this.tags = tags;
    }

    @Command
    public void onTag(CommandEvent event, @Param(value = "The user to mention", optional = true) Optional<User> user) {
        Tag tag = tags.byName(event.getGuild(), event.jdaEvent().getName());
        event.with().components("onDelete").reply(user.map(it -> it.getAsMention() + " ").orElse("") + tag.content());
    }

    @Button("Delete")
    public void onDelete(ComponentEvent event) {
        event.jdaEvent().getMessage().delete().queue();
    }
}
```
```java
jdaCommands.register(TagCommand.class, tag.name(), tag.description(), Set.of(guild.getIdLong()));
jdaCommands.updateGuildCommands(List.of(guild));
```

Just like interaction controllers, the class gets instantiated once per
[Runtime](../overview.md#runtime-scoped-instances) by the <Instantiator>, thus dependency injection works the same way.
Its components and modals get registered when the class is registered for the first time. If a command needs data of
its registration, use the name of the command to look it up.

[Auto complete](slash.md#auto-complete) works like for annotated commands. Because the name of the command is only
known at registration, reference the command by its method name, for example `@AutoComplete("onTag")`.

## Dynamic Options
If the options themselves are only known at runtime, use <RuntimeCommand>s. Their options are defined by a list of
<RuntimeCommand.Option>s and they are executed by a <RuntimeCommand.Handler> class. The handler receives the type adapted
option values in the order the options are defined in. If an optional option is missing, the value will be `null` or
the default value of a primitive type.

Just like interaction controllers, the handler gets instantiated by the <Instantiator>. Annotate it with
<io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction> to get one instance per
[Runtime](../overview.md#runtime-scoped-instances).

The handler can declare components and modals like an interaction controller. They get registered when the handler is
registered for the first time.

The name of a <RuntimeCommand> can define sub commands and sub command groups, just like the name of an annotated
command. All <RuntimeCommand>s registered together must share the same root name.

```java
@RuntimeInteraction
public class InstallHandler implements RuntimeCommand.Handler {

    @Override
    public void handle(CommandEvent event, List<Object> arguments) {
        event.reply("Installing " + arguments.getFirst());
    }
}
```
```java
RuntimeCommand install = new RuntimeCommand(
        "plugin install",
        "Install the plugin",
        List.of(new RuntimeCommand.Option(String.class, "version", "The plugin version", true)),
        null,
        InstallHandler.class
);
RuntimeCommand uninstall = new RuntimeCommand("plugin uninstall", "Uninstall the plugin", List.of(), null, UninstallHandler.class);

jdaCommands.register(Set.of(guild.getIdLong()), install, uninstall);
jdaCommands.updateGuildCommands(List.of(guild));
```

An option can have fixed choices or auto complete by a <RuntimeCommand.AutoCompleteHandler> class:

```java
new RuntimeCommand.Option(String.class, "version", "The plugin version", true)
        .withChoices(new Command.Choice("Stable", "1.2"), new Command.Choice("Beta", "1.3"));

new RuntimeCommand.Option(String.class, "version", "The plugin version", true)
        .withAutoComplete(VersionCompletion.class);
```

Like the <Min> and <Max> annotations, <RuntimeCommand.Option#withMin(long)> and <RuntimeCommand.Option#withMax(long)>
set the minimum and maximum value for numeral options or for Strings. Discord enforces both:

```java
new RuntimeCommand.Option(Integer.class, "count", "How many", false)
        .withMin(1)
        .withMax(10);
```

### Context Commands
User and message context commands with names only known at runtime are created with
<RuntimeContextCommand#message(String, CommandDefinition.CommandConfig, Class)> or <RuntimeContextCommand#user(String, CommandDefinition.CommandConfig, Class)>.
Their <RuntimeContextCommand.Handler> class receives the target <net.dv8tion.jda.api.entities.Message> or
<net.dv8tion.jda.api.entities.Member>. Because of the [Member][[net.dv8tion.jda.api.entities.Member]], user context commands can only be used in guilds.

```java
@RuntimeInteraction
public class QuoteHandler implements RuntimeContextCommand.Handler<Message> {

    @Override
    public void handle(CommandEvent event, Message message) {
        event.reply("> " + message.getContentRaw());
    }
}
```
```java
jdaCommands.register(Set.of(guild.getIdLong()), RuntimeContextCommand.message("Quote message", null, QuoteHandler.class));
```

## Guild Commands
If you pass guild ids, the command will be registered as a guild command for exactly these guilds. Otherwise, the
command will be registered as a global command. The <CommandScope> of a [CommandConfig][[CommandDefinition.CommandConfig]] is ignored for runtime
commands.

Guild commands are stored per guild. Thus, each guild can have its own command with the same name. Commands are unregistered by their root name. You can unregister
a command for one guild with <JDACommands#unregister(long, String)>, the command stays registered for its other guilds.
Global commands are unregistered with <JDACommands#unregister(String)>.

## Updating Commands
Registering and unregistering doesn't update the commands at Discord. Make all your changes first and then call
<JDACommands#updateGuildCommands(Collection)> or <JDACommands#updateGlobalCommands()>. If you move a command to other
guilds, you also have to update the guilds it was removed from.

Registering will throw an <InvalidDeclarationException> or a <io.github.kaktushose.jdac.exceptions.ConfigurationException> if

- Discord wouldn't accept the command, for example because of an invalid name or too many options
- no type adapter exists for one of its option types
- an annotated slash command with the same name exists
- a runtime command with the same name is already registered for one of the guilds or in the other <CommandScope>

??? tip "Unregistered Commands"
    Until the commands are updated, users can still execute an unregistered command. JDA-Commands will then reply
    with the <ErrorMessageFactory#getTimedOutComponentMessage(GenericInteractionCreateEvent)>.

## Localization
Runtime commands are [localized](localization.md) like annotated commands. The <Bundle> of a
<io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction> class is used as well. Keep in mind that the
localization keys contain the name passed at registration, for example `tag-show-description`.

## Limitations
Dynamic options don't support constraints, use a <io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction>
for those.

!!! tip
    Runtime commands can also use components of any class annotated with
    <io.github.kaktushose.jdac.annotations.interactions.Interaction>. Just pass the class when referencing the component:
    ```java
    event.with().components(Component.button(Pagination.class, "next")).reply("Page 1");
    ```
