# Contributing

Thank you for helping. Small, focused changes are the easiest to accept. For anything larger, open an issue first, so you don't do work that can't go in.

## A pull request

1. Fork the repository and make your change on a branch.
2. Check that it builds: `./gradlew :agent:assembleDebug`.
3. Try it on a phone, and say in the pull request which phone and Android version you used.

Keep code and texts in English, and put texts the user sees in `strings.xml`.

## How your change gets in

The agent is developed together with the zerotap app in a private repository, and each release is published here. When we accept a pull request, we take the change into that repository, and it comes back here with the next release, with you named as its author. That is why an accepted pull request is closed and not merged with the button.

By sending a change you agree that it is published under [GPL-3.0](LICENSE), and that zerotap may also use it in its own apps under other terms. The zerotap app shares some of this code and is not open source.

## Where things are

| Where | What |
|---|---|
| [`accessibility/`](agent/src/main/kotlin/com/inscode/zerotap/agent/accessibility) | Reading the screen and web pages, gestures, typing |
| [`tools/`](agent/src/main/kotlin/com/inscode/zerotap/agent/tools) | The tools, and how a screen becomes text |
| [`mcp/`](agent/src/main/kotlin/com/inscode/zerotap/agent/mcp) | The MCP server |
| [`ui/`](agent/src/main/kotlin/com/inscode/zerotap/agent/ui) | The screens of the app |
| [`AgentAidlService.kt`](agent/src/main/kotlin/com/inscode/zerotap/agent/AgentAidlService.kt) | The connection to zerotap |
| [`shared-agent-api/`](shared-agent-api) | What both apps share, with the MCP protocol itself |

Security problems: please see [SECURITY.md](SECURITY.md) and don't open an issue.
