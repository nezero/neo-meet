# Undo and backups

Neo Meet protects your work in three ways:

| Protection | What it's for |
|---|---|
| **Undo** and **Redo** | Taking back a change you've just made. |
| **Automatic backups** | Getting the meet back if the meet file is lost, deleted or damaged, for example on a USB stick that fails. |
| **Change history** | A record of every change, so the meet can be rebuilt as it was at any moment (see [Change history](meet-files.md#change-history)). |

## Undo and redo

Every change you save can be undone: adding, editing or deleting a team, athlete, event or entry, and changes to meet setup.

- **Undo:** choose **Edit → Undo**, or press <kbd>Ctrl</kbd>+<kbd>Z</kbd> (<kbd>⌘</kbd>+<kbd>Z</kbd> on a Mac). The menu shows what will be undone, for example **Undo Delete athlete Ava Adams**.
- **Redo:** choose **Edit → Redo**, or press <kbd>Ctrl</kbd>+<kbd>Y</kbd> on Windows, <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Z</kbd> on Linux, or <kbd>⌘</kbd>+<kbd>Shift</kbd>+<kbd>Z</kbd> on a Mac.

Undo goes back one change at a time, newest first, up to the last 100 changes. Making a new change after undoing clears **Redo**.

Undo puts back everything the change touched. For example, undoing **Delete athlete** brings back the athlete, their entries and their places on relays. Undoing **Delete event** brings back the event with all its entries and results.

### Undo straight after deleting

When you delete something, a message appears at the bottom of the window, for example **Removed Adams, Maya from event 1**. Click **Undo** in the message to bring it back.

![The message shown after removing an entry, with its Undo button](images/app/undo-prompt.png)

### Things to know

- Undo history lasts while the meet is open. Closing the meet or quitting Neo Meet clears it. The change itself stays saved.
- Undo and Redo are switched off while an editing window is open. Finish or cancel the window first.
- Undoing is a change too. It's saved straight away and appears in the meet's change history as, for example, "Undo: Delete athlete Ava Adams".

## Automatic backups

While a meet is open, Neo Meet saves a backup copy of it:

- when you open the meet,
- every 5 minutes, if anything has changed,
- when you close the meet or quit Neo Meet.

The **Meet** screen shows when the last backup was made, under **Automatic backup**.

Backups are kept **on this computer**, not next to the meet file. If the meet is on a USB stick or network drive and that fails, the backups are still on the laptop. The 20 newest backups of each meet are kept, and older ones are deleted automatically.

| Computer | Backups folder |
|---|---|
| Windows | `%LOCALAPPDATA%\NeoMeet\Backups` (usually `C:\Users\you\AppData\Local\NeoMeet\Backups`) |
| macOS | `~/Library/Application Support/NeoMeet/Backups` |
| Linux | `~/.local/share/NeoMeet/backups` |

Each meet has its own folder inside, named after the meet file. To open it, choose **File → Open Backups Folder**.

> **Note:** Backups protect against losing the file. They don't replace taking your own copy before a big change or at the end of each day with **File → Save Copy As…** (see [Making a copy](meet-files.md#making-a-copy)), ideally onto a different drive.

## Restore from a backup

1. Open the meet, if you still can. If the meet file is gone, see the tip below.
2. Choose **File → Restore from Backup…**. The backups are listed newest first, with the time each was made.
3. Click the backup you want and click **Restore as new file…**.
4. Choose a name and folder for the restored meet and click **Save**.

Neo Meet saves the backup as a new meet file and opens it. The meet you had open isn't changed, so nothing is lost if you pick the wrong backup.

![Choosing a backup to restore](images/app/restore-dialog.png)

> **Tip:** If the meet file itself is lost, open the backups folder in your file manager, copy the newest backup of the meet somewhere safe, and open the copy with **File → Open…**. Don't work on files inside the backups folder, because old backups are deleted automatically.
