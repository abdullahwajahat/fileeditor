# FileEditor

A Paper plugin that lets trusted staff browse and edit server files from inside the game.
`/files` opens a floating screen in front of you. You aim at things and click them, like using an app.

It is inspired by [Apps](https://modrinth.com/plugin/apps-beta), which showed that display entities
make a better in-game GUI than chest menus. It contains none of Apps' code (Apps is "All Rights Reserved").

**Needs:** Paper (or a fork such as Purpur) 26.3 or newer, on Java 25. Older servers refuse
the jar with "Unsupported API version 26.3".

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

### Browsing

`/files` opens the browser at the server folder. Click an entry to select it, and click it again
(or **Open**) to open it. `..` goes up a folder.

| Button | What it does |
| --- | --- |
| **New file** / **New folder** | Asks for a name in chat |
| **Rename** | Renames the selected file or folder |
| **Delete** | Click twice. It moves the selection to `plugins/FileEditor/trash/<date-time>/` instead of erasing it |

`/files plugins/Essentials/config.yml` opens a file directly (Tab-completes paths).

### Editing

The editor shows 16 lines at a time with line numbers and colors (see below). Nothing is written to disk until **Save**.

| Button | What it does |
| --- | --- |
| click a line | Select it. Click it again (or **Edit**) to retype it in chat |
| **Insert** / **Blank** | Add a typed line, or an empty one, below the selection |
| **Delete** / **Undo** | Remove the selected line / undo the last change |
| **Book** | Edit up to 80 lines at once in a Book and Quill (see below) |
| **Find** / **Next** | Type text to find (matching lines turn orange), or `:120` to jump to line 120 |
| **Save** | Write the file. The old version is backed up first |
| **Reload** | Shown after saving a file that has an `after-save` rule, e.g. `/essentials reload` for Essentials' configs |

### Editing many lines with a book

**Book** puts a Book and Quill in an empty hotbar slot and selects it. The book holds the lines from
the selected line onward, or from the top of the screen if none is selected. Right-click the book, edit
it like any book, and click **Done**. The lines are replaced, and Undo can take the change back.

Books keep spaces exactly, so this is the easiest way to fix indentation or change a whole section.
Each page break is a line break. The book can't be dropped, moved or kept: it disappears when you click
Done or **Cancel book**, close the editor, die or log out.

### Colors

YAML, `.properties`, TOML/INI and JSON files are colored: comments gray, keys aqua, numbers and
booleans gold, quoted text green. Other files are plain white.

### Indentation

The Minecraft client strips leading spaces from chat messages, so an edited line **keeps the indentation it had**.
A new line copies the indentation of the line above it. To set it yourself, start the message with `^N `:

- `^4 enabled: true` gives `    enabled: true`
- `^ enabled: true` gives `enabled: true` (no indent)
- `^` on its own gives an empty line

The client also collapses runs of spaces inside a message into one, and a message can be at most
256 characters. For those cases use **Book**, which has neither limit.

## Commands and permissions

| Command | What it does |
| --- | --- |
| `/files` (`/fe`) | Open the screen, or bring it back in front of you |
| `/files <path>` | Open a folder or file directly |
| `/files close` | Close the screen (asks first if there are unsaved changes) |
| `/files recenter` | Move the screen in front of you |
| `/files cancel` | Cancel a chat prompt or a book edit |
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
- **Backups and trash.** Before a file is overwritten, the old copy goes to `plugins/FileEditor/backups/<date-time>/<path>`.
  Deleted files and folders go to `plugins/FileEditor/trash/<date-time>/<path>`. Both are removed after
  14 days, at startup.
- **Careful renames and deletes.** A folder can't be renamed or deleted if anything inside it is blocked
  or read-only (so the `plugins` folder with its jars is safe), or if it holds over 2000 files. The
  server folder itself and FileEditor's own folder can't be changed.
- **Safe writes.** Files are written to a temporary file first and then moved into place, so a crash
  can't leave a half-written config.
- **Change check.** If the file changed on disk after you opened it, Save stops and offers **Overwrite** instead.
- **Audit log.** Every save, rename, delete and new folder is logged to the console and to
  `plugins/FileEditor/edits.log`.

Saving a file doesn't reload the plugin that uses it. Add an `after-save` rule in `config.yml` to get
a **Reload** button for it. It runs the command as you, so your own permissions apply.

## Building

GitHub Actions builds the jar on every push (`.github/workflows/build.yml`). Download it from the
run's **Artifacts**. Pushing a tag like `v0.1.0` also publishes a release.

Locally (needs Java 25 and Gradle 9): `gradle build`, or `gradle runServer` for a test server.

## Ideas for later

- Find and replace
- Copy files and restore them from the trash or backups with a button
- Check YAML for mistakes before saving
