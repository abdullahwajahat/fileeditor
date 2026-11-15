# FileEditor

A Paper plugin that lets trusted staff browse and edit server files from inside the game.
`/files` opens a floating screen in front of you. You aim at things and click them, like using an app.

It is inspired by [Apps](https://modrinth.com/plugin/apps-beta), which showed that display entities
make a better in-game GUI than chest menus. It contains none of Apps' code (Apps is "All Rights Reserved").

**Needs:** Paper (or a fork such as Purpur) 1.20.6 or newer, including 26.x, on Java 21+.

## How the screen works

| Part | How it is done |
| --- | --- |
| The screen | A flat panel of `TextDisplay` entities about 2.5 blocks in front of you. Only you can see them (`setVisibleByDefault(false)` + `showEntity`), and they are never saved to the world. |
| The cursor | Every tick your line of sight is intersected with the panel's plane. Whatever is under that point lights up, and a yellow `+` marks the spot. |
| Clicking | Left or right click anywhere. The click is cancelled, so you don't break blocks or hit mobs. |
| Scrolling | Scroll your hotbar (mouse wheel). The selected slot doesn't change while the screen is open. |
| Re-centre | Double-tap sneak, or run `/files` again. The screen also moves in front of you again if you walk more than 4 blocks away. |
| Typing | Buttons that need text ask for it in chat. Your next chat message is taken as the answer and is not broadcast. |

Apps sends its display entities as raw packets and needs a separate module for each Minecraft version.
This plugin uses Paper's own per-player entity visibility instead, so it needs no NMS code and no
other plugins.

## Using it

1. `/files` opens the browser at the server folder. Click a folder to go into it, or `..` to go up.
2. Click a file to open it. The editor shows 16 lines at a time with line numbers.
3. Click a line to select it, and click it again (or **Edit**) to change it. The chat prompt has a
   **[Put current text in chat box]** link: open chat with `T`, click the link, change the text and press Enter.
4. **Insert** adds a typed line below the selected one, **Blank** adds an empty line, **Delete** removes
   the selected line and **Undo** reverts the last change.
5. **Save** writes the file. Nothing is written to disk before that.

`/files plugins/Essentials/config.yml` opens a file directly (Tab-completes paths).

### Indentation

The Minecraft client strips leading spaces from chat messages, so an edited line **keeps the indentation it had**.
A new line copies the indentation of the line above it. To set it yourself, start the message with `^N `:

- `^4 enabled: true` gives `    enabled: true`
- `^ enabled: true` gives `enabled: true` (no indent)
- `^` on its own gives an empty line

The client also collapses runs of spaces inside a message into one, and a message can be at most
256 characters. Longer lines can be viewed but not retyped.

## Commands and permissions

| Command | What it does |
| --- | --- |
| `/files` (`/fe`) | Open the screen, or bring it back in front of you |
| `/files <path>` | Open a folder or file directly |
| `/files close` | Close the screen (asks first if there are unsaved changes) |
| `/files recenter` | Move the screen in front of you |
| `/files cancel` | Cancel a chat prompt |
| `/files reload` | Reload `config.yml` (closes open screens) |

| Permission | Default | Allows |
| --- | --- | --- |
| `fileeditor.view` | op | Browse and read files |
| `fileeditor.edit` | op | Change, create and save files (includes view) |
| `fileeditor.admin` | op | `/files reload` (includes edit) |

## Safety

Editing files gives a lot of power: `ops.json`, `server.properties` and every plugin config are files.
**Only give `fileeditor.edit` to people you would trust with the console.** Within that:

- **Sandbox.** Players can't leave `files.root` (default: the server folder). That covers `..` and
  symlinks pointing outside it.
- **Blocked paths.** These are hidden and can't be opened: jars, world region files, `.dat`/`.db`
  files, `libraries/`, `versions/` and `cache/`.
- **Read-only paths.** `logs/` and the plugin's own backups can be viewed but not saved.
- **Only text.** Files with NUL bytes, files that aren't valid UTF-8 and files over 512 KB are refused.
  This covers worlds, databases and big logs.
- **Formatting kept.** Line endings (`\n` or `\r\n`), the final newline and a UTF-8 BOM are written back as they were.
- **Backups.** Before a file is overwritten, the old copy goes to `plugins/FileEditor/backups/<date-time>/<path>`.
  Backup folders older than 14 days are removed at startup.
- **Safe writes.** Files are written to a temporary file first and then moved into place, so a crash
  can't leave a half-written config.
- **Change check.** If the file changed on disk after you opened it, Save stops and offers **Overwrite** instead.
- **Audit log.** Every save is logged to the console and to `plugins/FileEditor/edits.log`.

Saving a file doesn't reload the plugin that uses it. Use that plugin's reload command, or restart.

## Building

GitHub Actions builds the jar on every push (`.github/workflows/build.yml`). Download it from the
run's **Artifacts**. Pushing a tag like `v0.1.0` also publishes a release.

Locally (needs Java 25 and Gradle 9): `gradle build`, or `gradle runServer` for a test server.

## Ideas for later

- Edit a whole block of lines at once in a Book and Quill, instead of one chat message per line
- Search inside a file and jump to a line
- Run a plugin's reload command after saving
- Rename, copy and delete files
