# Terms
-project-name = JDA-Commands
-github = https://github.com/Kaktushose/jda-commands
-wiki = https://kaktushose.github.io/jda-commands/wiki

# Logging
multiple-autocomplete =
    Found multiple auto complete handler for parameter named "{ $name }" of slash command "/{ $command }":
        -> { $possibleAutoCompletes }
    Every command option can only have one auto complete handler. Please exclude the unwanted ones to enable auto complete for this command option.

starting-message =
             _ _____                _____                                          _       _____ __  __
            | |  __ \   /\         / ____|                                        | |     | ____/_ |/_ |
            | | |  | | /  \ ______| |     ___  _ __ ___  _ __ ___   __ _ _ __   __| |___  | |__  | | | |
        _   | | |  | |/ /\ \______| |    / _ \| '_ ` _ \| '_ ` _ \ / _` | '_ \ / _` / __| |___ \ | | | |
       | |__| | |__| / ____ \     | |___| (_) | | | | | | | | | | | (_| | | | | (_| \__ \  ___) || |_| |
        \____/|_____/_/    \_\     \_____\___/|_| |_| |_|_| |_| |_|\__,_|_| |_|\__,_|___/ |____(_)_(_)_|

        Welcome to JDA-Commands 5.1.1! What's new?
        -> Component Utils
        -> Improved KeyValueStore
        -> Bug Fixes

        Resources:
        -> Wiki:        https://kaktushose.github.io/jda-commands/wiki/
        -> Javadocs:    https://kaktushose.github.io/jda-commands/javadocs/5.1/
        -> Discord:     https://discord.gg/tmq9BrZEKb

# Internal Errors
internal-error = Please report this error the the devs of { -project-name } at: { -github }/issues

jda-context-cast = Cannot cast context to either JDA oder ShardManager class.
invocation-not-permitted = The definition must not be invoked at this point.
no-interaction-found = No interaction found.
default-switch = Should never occur.
reply-failed = Cannot reply to { $event }.
command-input-mismatch = Command input doesn't match command options length.
proteus-error = A Proteus error occurred: { $message }.
invalid-option-type = Invalid option type: { $type }.
localization-json-error =
    Component or Embed localization failed because of underlying JSON parsing error. This might be due to invalid user input. Raw JSON:
    { $rawJson }
wrong-labels = Failed to add child command: { $command }. { $labelCount ->
        [0] Cannot add child with empty labels.
        *[other] Cannot add a child with more than { $labelCount } labels.
    }
subcommand-with-children = Cannot transform node with children to SubcommandData.
null-member-context-command = Member for context command is null (not executed in a guild). This should not be possible.
emoji-not-loadable-from-resource = An error occoured while loading emoji called { $name } from resources at { $path }.
default-msg-not-in-bundle = No messages could be found for key { $key }, searched in bundle 'jdac' and 'jdac_default'
provider-invocation-failed = Execution of provider method "{ $class }#{ $method }" failed.

# Invalid Declaration
command-name-length = Invalid command name "{ $name }" for slash command "{ $method }". Slash commands can only have up to 3 labels.
invalid-option-data = { $type } is no valid option data type. { $guessedType }
runtime-command-root = All commands of the runtime command "{ $name }" must share the same root name.
dynamic-command-signature = Dynamic command "{ $method }" must not define a name or a description, they are given when it is registered.
command-target = Method "{ $method }" is no dynamic command. Annotate it with @Command(dynamic = true) inside a class annotated with @Interaction.
command-target-type = Method "{ $method }" defines a { $expected } command, but a { $actual } command was registered for it.
command-target-options = Method "{ $method }" declares options, but the registered CommandData defines its own. Register it with a CommandSpec instead.
command-data-subcommands = The runtime command "{ $name }" has sub commands. Register it with a target for each sub command instead.
command-targets = The targets of the runtime command "{ $name }" don't match its commands. Commands: { $commands }, targets: { $targets }.
command-limit = The runtime command "{ $name }" can't be registered: the { $scope } commands already reach the limit of { $limit } { $type } commands Discord allows.
command-spec-root = Only the root of the runtime command "{ $name }" may be registered without a target, once and together with its sub commands.
command-spec-name = Invalid name "{ $name }" of a runtime command. Each label may only contain lowercase letters, digits, "-" and "_", labels are separated by a single space.
no-validator-found = No Validator implementation found for annotation "{ $annotation }" used at parameter "{ $parameter }".
validator-type-not-supported =
    The "{ $annotation }" constraint doesn't support the type of parameter "{ $parameter }". Supported types:
        -> { $supportedTypes}
wildcard-optional = Generic parameter of Optional cannot be parsed to class. Please provide a valid generic type and don't use any wildcard.
unknown-command-type = Unknown command type isn't allowed here.
invalid-context-command-type = Invalid command type for context command! Must either be USER or MESSAGE
invalid-parameter = { $index ->
        [one] First
        [two] Second
        [few] Third
        *[other] { $index}th
    } parameter must be of type "{ $type }".
incorrect-method-signature =
    { $prefix }Invalid method signature.
        Expected: { $expected }
        Actual: { $actual }
incorrect-method-signature-hint = You forgot to add { $parameter } as the first parameter of the method.
member-context-guild = User context commands which use a Member object are only allowed to use InteractionContextType.GUILD.
    Change the InteractionContextType or use an User object instead.
jda-exception =
    { $cause }
    Interaction: "{ $type }" defined at "{ $class }#{ $method }".
should-never-be-thrown = This exception should never be thrown!
provider-not-found = Provider method "{ $class }#{ $method }" for option data choices doesn't exist.
provider-modifiers = Provider method "{ $class }#{ $method }" for option data choices must be public static.
provider-null = Provider method "{ $class }#{ $method }" for option data choices returned null.
provider-exception = Provider method "{ $class }#{ $method }" for option data choices has thrown an exception.

# Configuration Errors
resource-not-found = Failed to find resource "{ $resource }".
io-exception = "Failed to open file.
adapting-failed = Type adapting of option "{ $option }" failed.
option-conversion = The value of option "{ $option }" with type { $optionType } can't be adapted to { $target }. { $message }
no-type-adapting-path =
    Cannot create OptionData.
    There is no type adapting path to convert from OptionType "{ $optionType }" (underlying type: "{ $source }") to "{ $target }".
    Please add a respective TypeAdapter ("{ $source }" => "{ $target }) or change the OptionType.
cycling-dependencies =
    Cycling dependencies while getting implementations of "{ $type }".
        { $data }
duplicate-commands =
    Found multiple slash commands named "{ $display }". Please remove or change one to make them unique again.
        -> { $command }
        -> { $duplicate }
missing-implementation = No implementation for "{ $type }" found. Please provide.
multiple-implementations =
    Found multiple implementations of"{ $type }", please exclude the unwanted extension:
        { $found }

## properties
reserved-priority =
    The priority { $priority } can't be used.
    Priorities ranging from 0 to 100 and 2147483647 (Integer.MAX_VALUE) are reserved.

negative-priority = The priority { $priority } is invalid. Priories must be positive!

provided-property =
    The property { $property } can only be provided by JDA-Commands.
    You can't add custom PropertyProviders for it!

user-property =
    The property { $property } can only be set by the user via JDACBuilder.
    You can't add custom PropertyProviders for it!

property-not-set =
    Missing value for the required property { $property }.
    Please provide one via JDACBuilder or an Extension!

cycling-calls-itself = PropertyProvider cannot depenend on property { $property } while providing it! (provider in { $class })

cycling-tree =
    Cannot resolve property { $property }! Found cycling dependency:

    { $tree }

# ReplyException
duplicate-component =
    Reply failed due to duplicate component ids. This likely happened because you tried to reply to a ComponentEvent with keepComponents enabled.
    Try disabling keepComponents or assign different unique ids to your components.
outside-event-handler = This method cannot be used outside outside of an event handler because it relies on the Introspection API. Use the appropriate constructor instead.

# CustomId
invalid-runtime-id = Invalid runtime id! Must either be a UUID or "independent".
invalid-custom-id = Provided custom id is invalid.
independent-runtime-id = Provided custom id is runtime-independent.

# ConfigurableReply
modal-as-component = Modals cannot be attached as components! "{ $method }" is a modal method! You have to reply with "ModalReplyableEvent#replyModal".

# EditableConfigurableReply
component-replacer-v1 = Cannot use ComponentReplacers on a message that isn't Components V2. Upgrade this message to Components V2 first or
    use the V1 API for editing action components.
component-no-op-v1 = Cannot use no-op reply on a message that isn't Components V2. Upgrade this message to Components V2 first or
    use the V1 API for replying.

# ComponentEvent
remove-components-v2 = Cannot remove components on a message with Components V2. This would result in an empty message.

# ModalBuilder
no-text-input-found =
    No text input named { $input } found! Please check that the referenced text input parameter exists.
    Available text inputs for this modal are:
        "{ $available} "

# Helpers
detached-entity = { $class } doesn't support detached entities and cannot be used for user installable apps.
invalid-parameterized-type = Wrong parameterized type. { $class }<{ $type }> is needed.