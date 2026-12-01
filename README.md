# McRoastBot

Chat-only AI roast bot for Paper 1.21+ (`api-version: '1.21'`, `load: POSTWORLD`). Deterministic detectors decide what is interesting; the AI only roasts. No body, no position, no inventory, no OP, no grief—just cyan (`AQUA`) chat.

## Architecture

```text
event -> detector (cheap, sync) -> threshold? -> cooldowns?
  -> AI (client Pollinations PoW burst -> fallback to server keys, async)
  -> ResponseValidator -> RoastDiary (last 10/player) -> cyan chat
```

### Package Layout (`com.steelquill.mcroastbot`)
- `McRoastBotPlugin.java` — Main entrypoint (`JavaPlugin`), initializes encrypted `KeyStore`, loads/saves `bot.yml`, `keys.yml`, `diary.yml`, `optout.yml`, wires listeners, commands, and `RandomObserver`.
- `config/BotConfig.java` — Typed `config.yml` reader with defaults and validation.
- `core/` — Bukkit-free, unit-tested core logic:
  - `CooldownManager` — Per-player, global, per-event, and `"imma go get some milk brb"` backpressure cooldowns.
  - `RoastDiary` — Rolling 10-roast history per player persisted to `diary.yml` to prevent repeated punchlines, openers, emoji combos, or categories.
  - `ResponseValidator` — Enforces max character length (`200`), similarity threshold (`0.8` overlap rejection against diary), ALL-CAPS rules (`MURDER_BOUNTY` / `BOUNTY_CLAIM`), `NO_ROAST` handling, markdown/link stripping, and safety/PII/physicality blocklists.
  - `Observation`, `PromptBuilder`, `EventType` — Compacts world/entity snapshots into structured prompts alongside `system-prompt.txt`.
- `ai/` — Multi-provider OpenAI-compatible AI layer:
  - `AiGateway` — Async HTTP client (`java.net.http.HttpClient`) supporting `ROUND_ROBIN` and `FAILOVER_PREFERRED` rotation across 10 built-in providers (`pollinations`, `groq`, `nvidia`, `gemini`, `deepseek`, `openai`, `together`, `openrouter`, `fireworks`, `mistral`) plus custom `keyparty` gateways.
  - `KeyStore` — AES-256-GCM encryption at rest using a per-server 32-byte `.kek` file, automatic invalid-key disabling (`401`), and transient failure tracking (`402`/`429`/`5xx`).
  - `ChatPayload`, `AiProvider`, `Providers`, `RotationMode` — Zero-dependency JSON payload builder/parser and provider registry.
- `detect/` — `CraftCounter` (sliding window), `KillTracker` (sliding window), `BountyManager` (active murder bounties).
- `observe/` — Synchronous `ObserveGatherer` (6x4x6 block scan and nearby entity radius) + `RandomObserver` (periodic single-player check with configurable interval and jitter).
- `chat/` — `ChatDispatcher` (main-thread cyan chat broadcaster & milk-brb message), `RoastDispatcher` (single async funnel for passive roasts, direct OP/console tests, and canned self-tests), `ChatListener` (`@RoastBot` mention handling and OP `!`-command interception before chat broadcast).
- `listeners/` — `CraftListener` (mass-crafting), `KillListener` (villager/cute/baby mob mass-kills), `WorldListener` (Nether/End/rare biome transitions), `DeathListener` (bounty claims).
- `commands/` — `OptOutCommand` (`/optout`) and `MroastCommand` (`/mroast`, aliases: `/mroastbot`, `/roastbot`).

### Hybrid AI Routing (Client Pollinations PoW Burst + Server Keys)
- **Server-Side Keys Only:** All paid and personal API keys (`openai`, `groq`, `gemini`, `nvidia`, `deepseek`, `together`, `openrouter`, `fireworks`, `mistral`, `keyparty`) reside exclusively on the server inside AES-256-GCM encrypted `keys.yml`. Keys are never transmitted to clients.
- **Client-Side Pollinations PoW Burst Layer (Optional):** Pollinations' anonymous free tier enforces a strict `1 reply every 45 seconds per IP` rate limit (`402 FREE_LIMIT`) and uses `openai-fast` by default. Players running the optional companion client mod handle one-off Pollinations burst requests (`mcroastbot:pow` plugin messaging channel) using their own home IP cooldown rather than saturating the server's shared IP.
- **Seamless Server Fallback:** If a player is on a vanilla client, is currently within their 45-second client IP cooldown, returns a `402`/network error, or exceeds the client packet timeout, `RoastDispatcher` immediately falls back to your server-side `AiGateway` provider pool with zero chat interruption.

## Build & Offline Verification

### Build Plugin JAR
```bash
gradle build
```
The compiled artifact is output to `build/libs/mcroastbot-0.1.2.jar` (Java 21 target).

### Run Post-Build Offline Verification Suite
The repository includes a standalone verification harness in `tools/offline-verify/` with mocked Bukkit/Paper/Adventure stubs (`VerifyMain`, `IntegrationTest`, `ServerTest`) that tests the full pipeline without booting a live server:

```bash
mkdir -p tools/offline-verify/lib
curl -sL -o tools/offline-verify/lib/snakeyaml-2.2.jar \
  https://apache.org
rm -rf /tmp/mcverify-classes && mkdir -p /tmp/mcverify-classes
find src/main/java tools/offline-verify -name '*.java' > /tmp/mcsrc.txt
javac -encoding UTF-8 -cp tools/offline-verify/lib/snakeyaml-2.2.jar \
  -d /tmp/mcverify-classes @/tmp/mcsrc.txt
CP=/tmp/mcverify-classes:tools/offline-verify/lib/snakeyaml-2.2.jar
java -cp "$CP" verify.VerifyMain
java -cp "$CP" verify.IntegrationTest
java -cp "$CP" verify.ServerTest
```

## Server Setup

1. **Requirements:** Paper `1.21.x` server running **Java 21**. Drop `mcroastbot-0.1.2.jar` into `plugins/`.
2. **Optional Compatibility Soft-Depends:** `ViaVersion` + `ViaBackwards` (older/newer Java clients), `Geyser-Spigot` + `floodgate` (Bedrock players, Phase 2—untested). The plugin loads and runs without any soft-depends installed.
3. **First Boot (Zero-Config):** Start the server once to generate `plugins/McRoastBot/config.yml`, `.kek`, and `system-prompt.txt` defaults. The bot works immediately with **zero API keys** via Pollinations (`openai-fast`).
4. **Generated Plugin Data Files (`plugins/McRoastBot/`):**
   - `config.yml` — Main settings, thresholds, cooldowns, rare biomes, and custom regex filters.
   - `.kek` — 32-byte random AES-256 Key Encryption Key (`chmod 600` on POSIX filesystems).
   - `keys.yml` — AES-256-GCM encrypted API keys and disabled-key state (`chmod 600`).
   - `bot.yml` — Persisted custom bot name (`@RoastBot` by default).
   - `diary.yml` — Persisted per-player rolling 10-roast memory.
   - `optout.yml` — Persisted UUID list of opted-out players.

## Commands & Permissions

### Admin & Console Commands
Executable in-game by **OPs** via the `!` chat prefix (intercepted before public chat so keys never leak to chat logs) or from **console / OP** via `/mroast` (aliases: `/mroastbot`, `/roastbot`):

| In-Game OP (`!`) | Console / Command (`/mroast`) | Description |
| :--- | :--- | :--- |
| `!keyadd <provider> <key>` | `mroast keyadd <provider> <key>` | Encrypt and store an API key for `nvidia`, `groq`, `openai`, `gemini`, `deepseek`, `together`, `openrouter`, `fireworks`, or `mistral`. |
| `!apikeyparty <base-url> <key>` | `mroast apikeyparty <base-url> <key>` | Configure a custom OpenAI-compatible KeyParty gateway (`/chat/completions`) and store its key. |
| `!keyrotation <mode\|status>` | `mroast keyrotation <mode\|status>` | View current routing status or switch between `ROUND_ROBIN` and `FAILOVER_PREFERRED`. |
| `!changename <name>` | `mroast changename <name>` | Change the bot's display name and `@mention` trigger (3–16 chars: letters, digits, underscores). |
| `!aistatus` | `mroast status` | Show masked per-provider active key counts and diary player count (full keys are never displayed). |
| — | `mroast say <message>` | Send a direct prompt/message to the bot from console or OP and broadcast its reply. |
| — | `mroast live [event-type]` | Trigger a live AI test roast for a specific event type (`mention`, `craft`, `murder`, `bounty`, `dimension`, `random`). |
| — | `mroast aitest [event-type]` | Run `debug-canned-reply` from `config.yml` through `ResponseValidator -> RoastDiary -> ChatDispatcher` without spending an AI call. |

### Player Commands
- `/optout` or `!optout` — Toggles opt-out status for the player (persisted to `optout.yml`). Opted-out players are excluded from all passive detectors, random observer checks, and `@bot` mention replies.

## Behavior & Default Configuration (`config.yml`)

- **Chat Persona (`system-prompt.txt`):** Chaotic, sarcastic Gen Z Minecraft chat character (`@RoastBot`) that roasts gameplay, gear, and bad decisions—never gives tutorials, crafting recipes, moderation rulings, or fake physical-presence claims.
- **Mass-Crafting Roasts (`thresholds`):** Triggers within a rolling `10`-minute window (`window-minutes: 10`) when a player crafts more than `5` TNT (`tnt-craft: 5`), `10` boats (`boat-craft: 10`), or `12` armor stands (`armor-stand-craft: 12`).
- **Murder Bounties (`bounty-amount: 10000`):** Killing `3` villagers (`villager-kills: 3`) or `3` cute/baby mobs (`cute-mob-kills: 3`) in the 10-minute window triggers an **ALL-CAPS** `MURDER_BOUNTY` announcement for `10,000` doubloons. When another player kills the bounty target, `DeathListener` triggers an **ALL-CAPS** `BOUNTY_CLAIM` roast paying out the joke.
- **Dimension & Rare Biome Roasts:** Entering the Nether, The End, or configured `rare-biomes` (`mushroom_fields`, `deep_dark`, `cherry_grove`, `pale_garden`, `the_void`, `soul_sand_valley`) triggers a `DIMENSION` roast.
- **Mentions & Random Observer:** Mentioning `@RoastBot` in chat triggers a `MENTION` roast. `RandomObserver` runs every `180s` (`interval-seconds`) with up to `120s` random jitter (`jitter-seconds`), sampling one online player and one environment parameter. Uninteresting checks return `NO_ROAST` and stay silent.
- **Cooldowns & Backpressure:**
  - `per-player-seconds: 120` — Minimum gap between roasts targeting the same player.
  - `global-seconds: 45` — Minimum gap between any two bot messages server-wide.
