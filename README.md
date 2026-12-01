# FileEditor

Edit your server files from inside Minecraft. `/files` opens a floating screen in front of you where you can
browse folders, open configs and scripts, change them and save. `/console` shows the server console on the
same screen.

Other players don't see your screen, and nobody can use the plugin unless you put them in the config.

You need Paper (or a fork like Purpur) 26.3 or newer and Java 25. It won't load on older versions.

## Setup

1. Put the jar in `plugins` and start the server.
2. Open `plugins/FileEditor/config.yml` and add yourself:

   ```yaml
   allowed-players:
     - "069a79f4-44e9-4726-a5be-fca90e38aaf5"   # UUID
     - "Notch"                                  # or name
   ```

3. Run `/files reload` from the console, join and type `/files`.

UUIDs are better than names. If you use a name, it gets tied to the first account that joins with it
(saved in `owners.txt`), so someone else taking that name later won't get in.

Permissions and op do nothing here, only the list counts. The plugin's own config can't be opened in game,
so nobody can add themselves with it.

**Offline mode servers:** if `online-mode=false`, the plugin turns itself off, because anyone could join with
your name. If a secure proxy or a login plugin checks accounts for you, set `allow-offline-mode: true`.

## Giving other people access

Players in the config are owners. An owner can let someone else in with `/files access add <player>` and then
typing the code it shows with `/files access confirm <code>`. The player has to be online or have joined before.

People added this way can't add others and can't use `/console`. They only get the folders you list under
`granted-folders`, which is empty by default, so they can't open anything until you fill it in:

```yaml
granted-folders:
  - "plugins/Shop"
```

Be careful with folders of Skript, menu and command plugins. Their files can run console commands, so giving
someone those is close to giving them the console.

Taking someone's access away closes their screen and they lose unsaved changes. Removing an owner from the
config doesn't remove the people they added.

## Commands

| Command | |
| --- | --- |
| `/files` (or `/fe`, `/fileeditor`) | open the screen, or bring it back in front of you |
| `/files <path>` | open a file or folder directly |
| `/files close` | close it |
| `/files recenter` | move it in front of you |
| `/files cancel` | cancel a chat prompt or book edit |
| `/files reload` | reload the config (works from console too) |
| `/files access add <player>` | give access (owners) |
| `/files access confirm <code>` | confirm it (owners) |
| `/files access remove <player>` | take it away (owners) |
| `/files access list` | see who has access (owners) |
| `/console` | open the console (owners) |

## Controls

Look at something and click it. Scroll with the mouse wheel, or use the bar on the right: hold right click and
drag, or left click to grab it and left click again to let go. Double tap sneak to bring the screen back in
front of you.

When a button needs text, it asks in chat. Your next message is the answer and doesn't get sent to other
players or Discord.

## Browsing files

Click something to select it and click again to open it. Shift click (sneak and click) selects everything in
between, and Delete works on the whole selection. Files that can't be opened are gray.

Deleted files go to `plugins/FileEditor/trash` and stay there for 14 days. New files can start from a small
example (YAML, Skript, JSON, properties, text or Markdown).

Any text file up to 1 MB and 50,000 lines works. UTF-8, Latin-1 and UTF-16 (with a BOM) files are saved back in
the encoding they had. Worlds, databases and jars can't be opened.

## Editing

Click a line to select it, sneak and click another one to select everything between them. Click a selected line
again to retype it in chat. You can also insert, delete, copy, cut, paste, duplicate, move and indent lines, undo
and redo, and search. Typing `:120` in Find jumps to line 120. Nothing is written until you click **Save**.

To change a lot at once, click **Book**. It gives you a Book and Quill with the lines you selected, or up to 80
lines starting from the selected one. Edit it, click Done and the lines are replaced. A page break counts as a new
line. This is the easiest way to fix indentation.

Minecraft removes spaces at the start of chat messages, so an edited line keeps the indentation it had. Start your
message with `^4 ` to set it to 4 spaces, or `^ ` for none. A single `^` makes an empty line. Chat is also limited
to 256 characters, so use the book for longer lines.

Saving a file doesn't reload the plugin that uses it. You can add an `after-save` command in the config, which
gives you a Reload button after saving. It runs as you, with your permissions.

## Console

`/console` shows the last 1000 lines and updates live. Warnings are yellow and errors are red. To run a command,
click the green line at the bottom and type it in chat without `/`. It runs as the real console, so `stop` really
stops the server. Commands are logged with the name of whoever ran them.

If another plugin already uses `/console`, use `/fileeditor:console`.

## Security

Only give this to people you would trust with your console. Being able to edit `ops.json` or a Skript file is
basically the same thing.

- Nobody can leave the server folder (or whatever you set as `files.root`), including through symlinks.
- Start scripts, programs, jars, web scripts, keys, JVM arguments and anything starting with a dot can't be opened
  or created by anyone. Owners can still delete jars and start scripts.
- `config.yml`, `granted.txt` and `owners.txt` of this plugin are never shown.
- `libraries`, `versions` and `cache` are hidden, and `logs` is read only.
- `/sudo` and similar can't answer prompts or type console commands for you.
- The old file is backed up before every save and kept for 14 days. You can turn this off in the config.
- If a file changed on disk while you had it open, it asks before overwriting.
- Folders with blocked or read only files in them can't be renamed or deleted, so you can't remove `plugins` by
  accident.
- Each player is limited to 200 changes a minute.
- Saves, renames, deletes and new folders are logged in `plugins/FileEditor/edits.log`.

One thing I can't fix: the screen is made of display entities, so an op using `/data get entity`, or another
plugin, can read what's on it. Don't open passwords or the console while someone like that is online.

## Building

You need Java 25.

```
./gradlew build
```

The jar ends up in `build/libs`.

## Credits

The idea of using display entities for the screen came from [Apps](https://modrinth.com/plugin/apps-beta). No code
was taken from it.
