# NoConfirmationDialogs (NCD)

[![Modrinth downloads](https://img.shields.io/modrinth/dt/MaUBKwZX?style=flat-square)](https://modrinth.com/plugin/no-confirmation-dialogs)
[![GitHub downloads](https://img.shields.io/github/downloads/tommasobenatti/NoConfirmationDialogs/total?style=flat-square)](https://github.com/tommasobenatti/NoConfirmationDialogs/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/tommasobenatti/NoConfirmationDialogs/build.yml?branch=main&style=flat-square)](https://github.com/tommasobenatti/NoConfirmationDialogs/actions/workflows/build.yml)
[![License](https://img.shields.io/github/license/tommasobenatti/NoConfirmationDialogs?style=flat-square)](LICENSE)
![README image views](https://komarev.com/ghpvc/?username=tommasobenatti-NoConfirmationDialogs&label=README%20image%20views&style=flat-square&color=64748b)

[Download NoConfirmationDialogs on Modrinth](https://modrinth.com/plugin/no-confirmation-dialogs/versions) · [Compatibility](#compatibility) · [Changelog](CHANGELOG.md) · [Report an issue](https://github.com/tommasobenatti/NoConfirmationDialogs/issues)

Click **Accept** on a teleport request and the command runs without Minecraft's extra **Confirm Command Execution** screen. NCD works with the chat buttons your plugins already send. Players can join with a vanilla client.

## Installation

1. Download the JAR from [Modrinth](https://modrinth.com/plugin/no-confirmation-dialogs/versions). For Paper 1.20.5–1.21.5 with ViaVersion, [build the JAR from this repository](#build-and-contribute).
2. Put it in `plugins/` on your server or proxy, replacing any older copy.
3. Restart and reconnect. Existing chat buttons work without changing the plugins that send them.

| Where you install NCD | Which clicks it handles |
| --- | --- |
| Paper or Leaf | Chat sent by the backend, including system messages, disguised chat and unsigned player-chat decorations. |
| Velocity or BungeeCord | Chat sent by the proxy and system chat forwarded from the backend. |
| Proxy and every Paper or Leaf backend | Both paths, including backend chat the proxy forwards without decoding. Proxy command checks still apply. |

Use the same JAR on every layer where NCD is installed. NCD needs no configuration, database or packet library. Older Paper backends need ViaVersion on the backend to handle clicks from newer clients.

## Compatibility

Covered Minecraft clients are **1.21.6, 1.21.7, 1.21.8, 1.21.9, 1.21.10, 1.21.11, 26.1.1, 26.1.2, 26.2, 26.3, 26.4 and 26.4.1**. Clients before 1.21.6 do not show the confirmation screen this plugin targets.

| Server or proxy | Setup |
| --- | --- |
| Paper | Native support on the Minecraft releases listed above. |
| Paper 1.20.5–1.21.5 | Install ViaVersion on the Paper backend and connect with a client from the list above. |
| Leaf | Uses the Paper adapter. Tested on Leaf 26.3, including with ViaVersion installed. |
| Velocity and Velocity-CTD | Use a proxy build that supports your players' client protocols. NCD also handles encoded system chat and preserves Paper click callbacks alongside command buttons. |
| BungeeCord | Use a proxy build that supports your players' client protocols. |

For 26.4 and 26.4.1 clients on older Paper backends, use ViaVersion 5.13.2. The translated setup was tested on Paper 1.20.5 and 1.21.5 with ViaVersion 5.12.2 and a 1.21.6 client, directly and through both proxies. Use the Java version required by your host. NCD targets Java 21, and Minecraft 26.x requires Java 25.

NCD handles chat command clicks. Written books, custom dialogs and other plugins' own confirmation menus are outside its scope. Spigot, Folia, Minecraft snapshots and protocol translation on another machine are outside the supported matrix.

## How it works

When the server sends a chat button, NCD stores its command under a random token tied to the player's connection. The client sends back the token on click. NCD looks up the command and runs it as that player through the normal command handler, including permission checks and events that can cancel it. Outgoing text, colours, hover text, URLs and command suggestions keep their original behaviour.

When both layers run NCD, the backend registers its tokens with the proxy over the existing Minecraft connection. That lets the proxy apply its command rules even to chat packets it forwards as-is. The incoming click payload never supplies the command. NCD limits requests and retained tokens per connection. Reconnects and expired tokens require a fresh message. See the [security model](SECURITY.md) and [verification notes](docs/VERIFICATION.md).

## Build and contribute

Run `mvn clean verify`. Maven writes the plugin JAR to `target/`. See [QA instructions](qa/README.md) for the server and proxy tests. Include your host build, client version and where NCD is installed when reporting a bug.

Created and maintained by [Tommaso Benatti](https://github.com/tommasobenatti). NCD runs on [MCExp](https://mcexp.it). The custom-click idea was inspired by [DrexHD/remove-dialog-warning](https://github.com/DrexHD/remove-dialog-warning). [Servers using NCD](docs/SERVERS.md) · [MIT licence](LICENSE)
