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
| Scrolling | Scroll your hotbar (mouse wheel), and the view glides there. The selected slot moves while you scroll and is put back when the screen closes. |
| Scroll bar | On the right, when there is more than fits. Hold **right-click** on it and drag, or **left-click** to grab it and again to let go (Minecraft doesn't tell the server when the left button is released). Click beside the thumb to jump there. While you're on it, an invisible hitbox only you have is around your head, so holding the button is noticed. |
| Re-centre | Double-tap sneak, or run `/files` again. The screen also moves in front of you again if you walk more than 4 blocks away. |
| Typing | Buttons that need text ask for it in chat. Your next chat message is taken as the answer and is not broadcast. |

Apps sends its display entities as raw packets and needs a separate module for each Minecraft version.
This plugin uses Paper's own per-player entity visibility instead, so it needs no NMS code and no
other plugins.

## Who can use it

Only the **owners** listed under `allowed-players` in `plugins/FileEditor/config.yml`, and players an
owner gave access to in game. There are no permission nodes: being op or having `*` doesn't help, and
everyone else doesn't even see `/files`, `/fe` or `/fileeditor` in tab-complete.

```yaml
allowed-players:
  - "069a79f4-44e9-4726-a5be-fca90e38aaf5"   # a UUID (safest: it never changes)
  - "Notch"                                  # or a player name
```

Edit the list on the server itself (host panel, FTP), then run `/files reload` from the console.
FileEditor's own `config.yml` is **always hidden** in the editor and can't be opened, created, copied
over or renamed onto, so nobody can add themselves from in game. The list starts empty, so nobody
can use the plugin until you add someone.

A name is tied to the first account that joins with it (saved in `owners.txt`), so someone who takes the
name after a rename doesn't become an owner. UUIDs avoid the question.

**Offline mode:** with `online-mode=false`, anyone can join as anyone, so FileEditor turns itself off. If a
proxy or login plugin checks accounts for you, set `allow-offline-mode: true`.

### Giving access in game

Owners can let others in with `/files access add <player>`, then typing back the code they're shown, so
nobody can make an owner do it by accident. `/files access remove <player>` takes it away. Players given
access only reach the folders under `granted-folders` (none by default), and can only rename or delete text
files there. The player must be online or have joined before. Players given access can use everything
else, but **can't give or take access**; neither can the console. Taking access away closes their screen
at once, and unsaved changes are lost.

They're saved by UUID in `plugins/FileEditor/granted.txt`, which is hidden and protected like
`config.yml`. Removing an owner from `config.yml` doesn't remove the players they let in.

## Using it

### Browsing

`/files` opens the browser at the server folder. Click an entry to select it, and click it again
(or **Open**) to open it. `..` goes up a folder. File names are colored by type: YAML aqua, Skript
green, JSON gold, properties/TOML purple.

**Shift-click** (sneak and click) selects everything from the first entry you clicked to this one, in
the order shown. Delete then acts on all of them.

Every file is listed. Files that can't be opened (see below) are greyed out, but you can still select,
rename and delete them.

| Button | What it does |
| --- | --- |
| **New file** | Pick a type (empty, YAML, Skript, JSON, properties, text, Markdown), then type a name. The extension is added for you, and the file starts with a small example. It's created when you click Save |
| **New folder** | Asks for a name in chat |
| **Duplicate** | Copies the selected file under a new name (`-copy` is suggested) |
| **Rename** | Renames the selected file or folder |
| **Delete** | Click twice. It moves everything selected to `plugins/FileEditor/trash/<date-time>/` instead of erasing it |

`/files plugins/Skript/scripts/shop.sk` opens a file directly (Tab-completes paths).

### Which files

Any text file up to 1 MB: `.yml`, `.sk`, `.properties`, `.json`, `.toml`, `.txt`, `.conf`, `.md`,
`.lang` and so on. Files that aren't UTF-8 (common for older Skript and `.properties` files saved on
Windows) open as Latin-1, and UTF-16 files with a byte order mark open too. Either way the file is
saved back in the same encoding, and the title shows `[Latin-1]` or `[UTF-16]`. Binary files (worlds,
databases, jars) are refused.

### Editing

The editor shows 16 lines at a time with line numbers and colors. Nothing is written to disk until **Save**.

**Selecting:** click a line to select it, and its full text shows on the status line. **Sneak and
click** another line to select everything in between. Most buttons work on the selection.

| Button | What it does |
| --- | --- |
| click a selected line again, or **Edit** | Retype that line in chat. With several lines selected, Edit opens them in a book |
| **Insert** / **Blank** | Add a typed line, or an empty one, below the selection |
| **Delete** | Remove the selected lines |
| **Copy** / **Cut** / **Paste** | Copy lines, then paste them below the selection. The clipboard stays while the screen is open, so you can paste into another file |
| **Duplicate** | Copy the selected lines right below themselves |
| **Move up** / **Move down** | Move the selected lines up or down by one |
| **Indent** / **Outdent** | Add or remove one indent step on the selected lines. It matches the file's style: 2 spaces, 4 spaces or a tab |
| **Undo** / **Redo** | Step back and forward through changes |
| **Book** | Edit many lines at once in a Book and Quill (see below) |
| **Find** / **Next** | Type text to find (matching lines turn orange), or `:120` to jump to line 120 |
| **Save** | Write the file. The old version is backed up first |
| **Reload** | Shown after saving a file that has an `after-save` rule, e.g. `/sk reload shop` for a Skript script |

### Editing many lines with a book

**Book** puts a Book and Quill in an empty hotbar slot and selects it. With a range selected, the
book holds exactly those lines. Otherwise it holds the lines from the selected line onward (up to 80).
Right-click the book, edit it like any book, and click **Done**. The lines are replaced, and Undo can
take the change back.

Books keep spaces exactly, so this is the easiest way to fix indentation or change a whole section.
Each page break is a line break. The book can't be dropped, moved or kept: it disappears when you click
Done or **Cancel book**, close the editor, die or log out.

### Colors

YAML, `.properties`, TOML/INI and JSON files are colored: comments gray, keys aqua, numbers and
booleans gold, quoted text green. Skript files show comments gray, lines ending in `:` (events,
commands, `trigger:`, `if ...:`) gold, `"text"` green and `{variables}` aqua. Other files are plain white.

### Indentation

The Minecraft client strips leading spaces from chat messages, so an edited line **keeps the indentation it had**.
A new line copies the indentation of the line above it. To set it yourself, start the message with `^N `:

- `^4 enabled: true` gives `    enabled: true`
- `^ enabled: true` gives `enabled: true` (no indent)
- `^` on its own gives an empty line

The client also collapses runs of spaces inside a message into one, and a message can be at most
256 characters. For those cases use **Book**, which has neither limit.

## Commands

All of these work only for owners and players they gave access to. The console can run `/files reload`.

| Command | What it does |
| --- | --- |
| `/files` (`/fe`, `/fileeditor`) | Open the screen, or bring it back in front of you |
| `/files <path>` | Open a folder or file directly |
| `/files close` | Close the screen (asks first if there are unsaved changes) |
| `/files recenter` | Move the screen in front of you |
| `/files cancel` | Cancel a chat prompt or a book edit |
| `/files reload` | Reload `config.yml` (closes open screens and updates who can see the commands) |
| `/files access add <player>` | Owners only: give a player access |
| `/files access remove <player>` | Owners only: take away access given in game |
| `/files access list` | Owners only: who was given access, and by whom |
| `/console` | Owners only: open the live server console on the screen |

### The console

`/console` is only for owners (the players in `config.yml`), not for players they gave access to, and is
hidden from everyone else. It opens the same screen as `/files`, showing the console live, with the last
1000 lines to scroll back through: warnings are yellow and errors red. Nothing is printed in your chat.

To run a command, click the green line under the output and type the command in chat **without `/`**. It
runs as the real console, so anything the console can do works, including `stop`. Each click takes one
command. While the line is waiting, your next chat message is the command, so use **Cancel typing** if
you change your mind. What you type isn't sent to other players or Discord. Every command is logged with
who ran it.

Only what you type yourself counts. Chat sent as you by another plugin (such as Essentials' `/sudo`) is
never taken as a command, and `/console` followed by a command runs nothing. `/files` goes back to your
files.

If another plugin already has `/console`, use `/fileeditor:console`.

## Safety

Editing files gives a lot of power: `ops.json`, `server.properties`, Skript scripts (which can run
console commands) and every plugin config are files. **Only list people, or give access to people, you
would trust with the console.** Within that:

- **Sandbox.** Players can't leave `files.root` (default: the server folder). That covers `..` and
  symlinks pointing outside it.
- **Blocked paths.** Blocked files (jars, world region files, `.dat`/`.db` files) are listed but can't be
  opened, even after being renamed or deleted to the trash. Blocked folders (`libraries/`, `versions/`,
  `cache/`) are hidden, and nothing in them can be renamed or deleted.
- **Read-only paths.** `logs/` and the plugin's own backups can be viewed but not saved.
- **Nothing that runs on the machine.** Start scripts, programs, jars, web scripts, keys, JVM arguments and
  anything starting with a dot (like `.ssh`) can't be opened, created, or renamed into, by anyone. A jar or
  start script can still be deleted by an owner.
- **Own config hidden.** `plugins/FileEditor/config.yml`, `granted.txt` and `owners.txt` (who has access) can
  never be seen or changed in game, whatever the config says.
- **Only what you type.** Prompts take chat from your own game, for a minute, never from `/sudo`.
- **Limits.** 50,000 lines per file, 200 changes a minute per player, and no duplicating big files.
- **Not covered.** The screen is made of entities, so an op or plugin that reads entity data
  (`/data get entity`) can read what's on it. Don't open secrets while someone like that is on.
- **Only text.** Binary files (NUL bytes or many control characters) and files over 1 MB are refused.
  Characters a Latin-1 file can't hold (like emoji) are refused on Save instead of being turned into `?`.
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
