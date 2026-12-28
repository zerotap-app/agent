<div align="center">

<a href="https://zerotap.app"><img src="docs/banner.png" alt="zerotap agent. Give any AI an Android phone." width="100%"></a>

<h3>The open-source app that lets AI see your Android screen, tap and type.</h3>

Works with <b>zerotap</b>, <b>Claude</b>, <b>ChatGPT</b>, <b>Cursor</b> and any other MCP client.<br>
No root. No USB cable. No ADB.

[![Stars](https://img.shields.io/github/stars/zerotap-app/agent?style=flat-square&logo=github)](https://github.com/zerotap-app/agent/stargazers)
[![Downloads](https://img.shields.io/github/downloads/zerotap-app/agent/total?style=flat-square&color=brightgreen)](https://github.com/zerotap-app/agent/releases)
[![Release](https://img.shields.io/github/v/release/zerotap-app/agent?style=flat-square)](https://github.com/zerotap-app/agent/releases/latest)
[![Build](https://img.shields.io/github/actions/workflow/status/zerotap-app/agent/build.yml?branch=main&style=flat-square)](https://github.com/zerotap-app/agent/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Android 8+](https://img.shields.io/badge/Android-8%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#quick-start)
[![Discord](https://img.shields.io/badge/Discord-join-5865F2?style=flat-square&logo=discord&logoColor=white)](https://discord.gg/XyMpNdF2Va)

[**Website**](https://zerotap.app) · [**Quick start**](#quick-start) · [**Connect your AI**](#connect-your-ai) · [**Tools**](#tools) · [**FAQ**](#faq) · [**Discord**](https://discord.gg/XyMpNdF2Va)

<img src="docs/demo.webp" alt="Asked to invite Tom for a beer, the AI reads the screen, opens WhatsApp, writes the message and agrees on a time" width="100%">

<sub>zerotap at work through this app. Screens are simulated. <a href="https://www.youtube.com/watch?v=_xakhSY34Ek">Watch the full film</a> (53 s)</sub>

</div>

> [!WARNING]
> **Security notice:** Only download zerotap agent from the official repository, **[github.com/zerotap-app/agent](https://github.com/zerotap-app/agent)**. If you see "forked from" at the top of the page, you are on a copy that may contain a modified APK. The official link is always on [zerotap.app](https://zerotap.app).

## Just ask

> *"Ask Tom if he's up for a beer tonight and sort out the details."*
>
> *"Post my latest photo to Instagram. Write the caption yourself, and ask me before you post."*
>
> *"Move my 3 pm to tomorrow and let Anna know."*
>
> *"Find a pharmacy that is open now and start the navigation."*

The AI works in the apps you already have. They don't need an API or an integration.

> [!IMPORTANT]
> AI can make mistakes. You are responsible for what you ask it to do. Keep an eye on it when it comes to payments, messages and anything you can't undo.

## Quick start

**1. Install the agent.** Open this on your phone:

[![Download the APK](https://img.shields.io/badge/Download-zerotap--agent.apk-white?style=for-the-badge&logo=android&logoColor=white&labelColor=black)](https://github.com/zerotap-app/agent/releases/latest/download/zerotap-agent.apk)

**2. Turn it on.** Open zerotap agent and follow its steps. Android 13 and later ask you to *allow restricted settings* first, as for every app from outside a store.

**3. Pick your AI.**

| | zerotap | Your own AI app |
|---|---|---|
| **What it is** | The AI assistant this app was made for | Claude, ChatGPT, Codex, Cursor, … |
| **You talk to it** | On the phone, by voice or text | On your computer |
| **Set up** | [Get zerotap on Google Play](https://play.google.com/store/apps/details?id=com.inscode.zerotap). It connects by itself | [Turn on the MCP server](#connect-your-ai) and copy its settings |
| **Account** | zerotap Cloud, or your own API key | None with us |

<div align="center"><img src="docs/screens.png" alt="zerotap agent: the main screen, the list of tools with a switch for each, and the MCP server turned on" width="760"></div>

## Why zerotap agent

- **Text, not pixels.** The screen reaches the AI as structured text with every button and field, so it works with models that can't see pictures. Screenshots are there for maps, photos and games.
- **Whole web pages at once.** `read_page` returns everything on the page, without scrolling through it.
- **Types like a keyboard.** Text arrives the way a real keyboard sends it, also in editors that would otherwise lose it (Android 13 and later).
- **You hold the switches.** More than 30 tools, each with its own switch. Contacts, SMS, calls and location stay off until you allow them.
- **Private.** No analytics, no ads, no server of ours. The code is here to check.
- **Small.** A 2.5 MB app.

## Connect your AI

In zerotap agent, turn on **MCP server**. You get an address and a token, ready to copy. The phone and the computer must be on the same network.

<details open>
<summary><b>Claude Code</b></summary>

```bash
claude mcp add --transport http zerotap-agent \
  http://<phone-ip>:8486/mcp \
  --header "Authorization: Bearer <token>"
```

</details>

<details>
<summary><b>Claude Desktop, OpenClaw</b></summary>

Add this to the MCP config file:

```json
{
  "mcpServers": {
    "zerotap-agent": {
      "command": "npx",
      "args": [
        "mcp-remote",
        "http://<phone-ip>:8486/mcp",
        "--header",
        "Authorization: Bearer <token>",
        "--allow-http"
      ]
    }
  }
}
```

</details>

<details>
<summary><b>ChatGPT desktop app, Codex</b></summary>

Add this to `~/.codex/config.toml`:

```toml
[mcp_servers.zerotap-agent]
url = "http://<phone-ip>:8486/mcp"
http_headers = { "Authorization" = "Bearer <token>" }
```

ChatGPT in the browser can't reach a phone on your home network.

</details>

<details>
<summary><b>Cursor</b></summary>

Add this to `~/.cursor/mcp.json`:

```json
{
  "mcpServers": {
    "zerotap-agent": {
      "url": "http://<phone-ip>:8486/mcp",
      "headers": { "Authorization": "Bearer <token>" }
    }
  }
}
```

</details>

<details>
<summary><b>VS Code</b></summary>

Add this to `.vscode/mcp.json`:

```json
{
  "servers": {
    "zerotap-agent": {
      "type": "http",
      "url": "http://<phone-ip>:8486/mcp",
      "headers": { "Authorization": "Bearer <token>" }
    }
  }
}
```

</details>

<details>
<summary><b>Any other client</b></summary>

```
Address:   http://<phone-ip>:8486/mcp
Transport: Streamable HTTP
Header:    Authorization: Bearer <token>
```

If your client only starts commands, connect through `mcp-remote`, as in the Claude Desktop example.

</details>

> [!IMPORTANT]
> The connection is plain HTTP. Use it on a network you trust, and turn the server off when you don't need it.

## Tools

| | |
|---|---|
| **See** | `get_screen_state` `read_page` `take_screenshot` `await_screen_change` `find_app` `get_device_status` |
| **Touch** | `click_node` `long_click_node` `tap_screen` `long_tap_screen` `swipe_screen` `drag_and_drop` `zoom_screen` |
| **Type** | `type_text` `submit_text` |
| **Move around** | `launch_app` `navigate_back` `navigate_home` `navigate_recents` `show_all_apps` |
| **Device** | `volume_get` `volume_set` `ringer_mode_set` `flashlight_set` `wifi_status` `bluetooth_status` |
| **Screen** ¹ | `brightness_get` `brightness_set` `screen_timeout_set` `auto_rotate_get` `auto_rotate_set` |
| **People and places** ¹ | `contacts_search` `sms_send` `phone_call` `location_get` |
| **Do Not Disturb** ¹ | `dnd_get` `dnd_set` |

<sub>¹ Needs a permission you give in the app. `take_screenshot` needs Android 11 or later.</sub>

## How it works

```mermaid
flowchart LR
    Z["zerotap<br/>on the same phone"] -- "AIDL" --> A["zerotap agent"]
    M["Claude, Cursor, …<br/>on your network"] -- "MCP + token" --> A
    A -- "Accessibility Service" --> P["The app on screen"]
```

There is no AI inside. The agent describes the screen, the AI picks a tool, the agent carries it out, and the AI looks again.

<details>
<summary><b>What the AI sees, and what it answers</b></summary>

```xml
<app package="com.example.mail">
  <EditText txt="Search in mail" nid="9f2c41d07b3e8a56" clickable editable b="48,96,1032,192" />
  <Button dsc="Compose" nid="4be1920c6fd3a718" clickable b="780,2050,1032,2190" />
</app>
```

```json
{
  "name": "click_node",
  "arguments": { "nid": "4be1920c6fd3a718", "content": "Compose", "reason": "Start a new e-mail" }
}
```

</details>

## Privacy and security

- The agent sends nothing on its own. It answers the zerotap app on the same phone and, if you turn on the MCP server, clients that have your token.
- It stores no screens. What the AI sees goes to the model you chose in zerotap or in your MCP client.
- Hidden passwords normally reach the agent as dots. Anything visible on the screen can be read.

<details>
<summary><b>Every permission, and what it is for</b></summary>

| Permission | What it is for |
|---|---|
| Accessibility Service | Read the screen, tap, type, take screenshots |
| Internet, network and Wi-Fi state | The MCP server and `wifi_status` |
| Notifications, foreground service | Keep the MCP server running |
| See installed apps | `find_app` and `launch_app` |
| Location, Bluetooth | `location_get`, the Wi-Fi name, paired devices. Android's own geocoder turns the position into an address |
| Contacts, SMS, Phone | `contacts_search`, `sms_send`, `phone_call` |
| Modify system settings | Brightness, screen timeout, rotation |
| Do Not Disturb access | `dnd_get` and `dnd_set` |
| Camera | Not used: the camera tool in the code is switched off |

</details>

### Check that your APK is ours

```bash
apksigner verify --print-certs zerotap-agent.apk
```

The certificate's SHA-256 must be:

```
96cdcb6488d2f3f0e98f09b961bd0d384c08a71ee50bc7542371a7b015c974bf
```

You can also build the app yourself: version 3.2.3 from this code holds the same files as the official APK, byte for byte, apart from the signature and a build note about git.


Found a security problem? Please report it privately, as described in [SECURITY.md](SECURITY.md).

## FAQ

<details>
<summary><b>Do I need the zerotap app?</b></summary>

No. With the MCP server, zerotap agent works on its own with Claude, ChatGPT, Codex, Cursor and others, without an account. With [zerotap](https://zerotap.app) you don't need a computer: you talk to your phone directly.

</details>

<details>
<summary><b>Why isn't it on Google Play?</b></summary>

Google Play does not allow AI agents to use the Accessibility API. That is why the part that touches the phone is a separate app, and why its code is open.

</details>

<details>
<summary><b>Is zerotap itself open source?</b></summary>

No. zerotap is on Google Play and closed. Everything that reads your screen and taps on your behalf is in this repository.

</details>

<details>
<summary><b>Does it work on a locked phone?</b></summary>

No. Wake and unlock the phone first.

</details>

<details>
<summary><b>How do I update it?</b></summary>

Install the newest APK over the old one. If you use zerotap, it tells you when there is a new version.

</details>

## Build from source

You need JDK 17 and the Android SDK, platform 36.

```bash
git clone https://github.com/zerotap-app/agent.git
cd agent
./gradlew :agent:assembleRelease
```

The APK is in `agent/build/outputs/apk/release`, signed with your debug key. Uninstall the official app before you install it: Android does not mix two signatures. zerotap connects to your build just the same.

## Contributing

Bug reports, ideas and pull requests are welcome.

- [Report a bug or suggest something](https://github.com/zerotap-app/agent/issues/new/choose)
- [Read how to contribute](CONTRIBUTING.md), with a map of the code
- [Talk to us on Discord](https://discord.gg/XyMpNdF2Va)

If zerotap agent is useful to you, a star helps others find it.

## License

[GPL-3.0](LICENSE). The zerotap name and logo are not part of it: a version you change and pass on needs its own name. The Inter font is under the [SIL Open Font License](licenses/Inter-OFL.txt).

<div align="center"><br><a href="https://zerotap.app"><b>zerotap.app</b></a></div>
