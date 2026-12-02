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

Undo and Redo are saved in the meet file, so they still work after you close the meet, quit Neo Meet or restart the computer. When you open the meet again, **Edit → Undo** offers the last change you made.

Undo puts back everything the change touched. For example, undoing **Delete athlete** brings back the athlete, their entries and their places on relays. Undoing **Delete event** brings back the event with all its entries and results.

### Undo straight after deleting

When you delete something, a message appears at the bottom of the window, for example **Removed Adams, Maya from event 1**. Click **Undo** in the message to bring it back.

![The message shown after removing an entry, with its Undo button](images/app/undo-prompt.png)

### Things to know

- Undo travels with the meet file. If you copy the meet to another computer, you can undo there too. A restored backup has the undo list it had when the backup was made.
- If the meet was changed in a way Neo Meet can't undo safely, the undo list is cleared when the meet is opened, and **Undo** is greyed out.
- Undo and Redo are switched off while an editing window is open. Finish or cancel the window first.
- With [several windows](main-window.md#several-windows) open, they share one undo list: **Edit → Undo** undoes the meet's last change, whichever window made it.
- While you're typing in a text box, such as the athlete search, <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes your typing only. Click outside the box, or use **Edit → Undo**, to undo a change to the meet.
- Undoing is a change too. It's saved straight away and appears in the meet's change history as, for example, "Undo: Delete athlete Ava Adams".

## Automatic backups

While a meet is open, Neo Meet saves a backup copy of it:

- when you open the meet,
- every 5 minutes, if anything has changed (you can change how often, see [Backup settings](#backup-settings)),
- when you close the meet or quit Neo Meet.

The **Meet** screen shows when the last backup was made, under **Automatic backup**.

Backups are kept **on this computer**, not next to the meet file. If the meet is on a USB stick or network drive and that fails, the backups are still on the laptop. The 20 newest backups of each meet are kept, and older ones are deleted automatically. You can also have every backup copied to a second folder, such as a USB stick (see below).

| Computer | Backups folder |
|---|---|
| Windows | `%LOCALAPPDATA%\NeoMeet\Backups` (usually `C:\Users\you\AppData\Local\NeoMeet\Backups`) |
| macOS | `~/Library/Application Support/NeoMeet/Backups` |
| Linux | `~/.local/share/NeoMeet/backups` |

Each meet has its own folder inside, named after the meet file. To open it, choose **File → Open Backups Folder**.

> **Note:** Backups protect against losing the file. They don't replace taking your own copy before a big change or at the end of each day with **File → Save Copy As…** (see [Making a copy](meet-files.md#making-a-copy)), ideally onto a different drive.

## Backup settings

Choose **File → Backup Settings…** to change how backups are made. The settings apply to every meet on this computer.

![The Backup settings window](images/app/backup-settings.png)

| Setting | What it means |
|---|---|
| Minutes between backups | How often the open meet is backed up while it's changing, from 1 to 60 minutes. The default is 5. |
| Backups kept per meet | How many backups of each meet to keep in each backup folder, from 1 to 200. The default is 20. When you lower it, older backups are deleted straight away. |
| Second backup folder | Another folder that also gets every backup. Click **Choose folder…** to pick one, or **Don't use a second folder** to stop. |

### A second backup folder

Backups on this computer are lost if the laptop itself fails or is stolen. A second backup folder on a USB stick, an external drive or a network drive protects against that.

When you choose a second folder, Neo Meet creates a folder called **NeoMeet Backups** inside it, and saves each backup there as well as on this computer.

- If the drive isn't connected, Neo Meet tells you once and carries on making backups on this computer. When the drive is back, the next check (within the backup interval) catches it up with the latest backup, even if nothing has changed since.
- Backups in the second folder are listed in **File → Restore from Backup…** too, marked "second backup folder".
- On another computer, open a backup straight from the **NeoMeet Backups** folder with **File → Open…** (copy it somewhere else first, see the tip below).

> **Tip:** Use a different drive from the one the meet file is on. If the meet file is on the USB stick, a second folder on the same stick doesn't add much.

## Restore from a backup

1. Open the meet, if you still can. If the meet file is gone, see the tip below.
2. Choose **File → Restore from Backup…**. The backups are listed newest first, with the time each was made. Backups in the [second backup folder](#a-second-backup-folder) are included.
3. Click the backup you want and click **Restore as new file…**.
4. Choose a name and folder for the restored meet and click **Save**.

Neo Meet saves the backup as a new meet file and opens it. The meet you had open isn't changed, so nothing is lost if you pick the wrong backup.

![Choosing a backup to restore](images/app/restore-dialog.png)

> **Tip:** If the meet file itself is lost, open the backups folder in your file manager, copy the newest backup of the meet somewhere safe, and open the copy with **File → Open…**. Don't work on files inside the backups folder, because old backups are deleted automatically.
