# Troubleshooting

When something goes wrong, Neo Meet shows a **Something went wrong** box with a message. This page explains each message and what to do.

## Asking for help

Choose **Help → About Neo Meet** (on a Mac, **Neo Meet → About Neo Meet**) to see which version you have. Click **Copy details** and paste them into your email or report: they say which version of Neo Meet, Java and the operating system you're using, and where the open meet and its backups are.

## "Neo Meet closed unexpectedly"

Last time, Neo Meet ran into an error it couldn't handle and closed. Your meet is safe: every change is saved the moment it's made, and there are automatic backups. Reopen the meet and carry on.

The details are in a log file, `crash.log`, in Neo Meet's data folder (the message says where; **Help → About Neo Meet** shows it too). If it happens again, click **Copy details** in the message and send them, with what you were doing at the time, to whoever supports your Neo Meet installation.

## "… is not a Neo Meet file"

The file you tried to open isn't a Neo Meet meet. It might be a different kind of file renamed to `.neomeet`, a file from another program, or a damaged copy.

- Check that you picked the right file.
- If a copy came from a USB stick or a download, copy it again. It may not have copied completely.
- Restore an automatic backup (see [Restore from a backup](undo-backups.md#restore-from-a-backup)), or open a copy made with **File → Save Copy As…**.

## "… was saved by a newer version of Neo Meet"

The meet was last saved by a newer version of Neo Meet than the one on this computer. [Install the latest version](installing.md#upgrading) and open the meet again. The file hasn't been changed.

## "A file already exists at …"

Neo Meet never overwrites an existing file when creating a meet, saving it under a new name (Save As) or saving a copy. The meet you're working on stays open as it was. Choose a different file name, or delete or rename the existing file first.

## "Meet file not found"

The meet has been moved, renamed or deleted since you last opened it, or it's on a USB stick or network drive that isn't connected. Neo Meet removes it from **Open Recent**. Use **File → Open…** to find it in its new location.

## A box is outlined in red when I click Save

Something in that box is missing or not in the expected form. The message underneath says what's wrong, and nothing has been saved yet. Common ones:

- **"Use the form MM/DD/YYYY"** (or another form): type the date in the style the message shows, or year first like `2026-12-12`, or pick it with the calendar button. The style is set in **File → Preferences** (see [Typing dates](main-window.md#typing-dates)).
- **"… must be a whole number of … lengths"**: an event's distance must fit the pool. See [Events](meet-setup.md#events).
- **"Not a valid time"**: type times like `1:05.39`, `65.39` or `10539`. See [Typing seed times](entries.md#typing-seed-times).

## "Team code … is already used by …"

Each team needs its own code. Choose a different code, or edit the existing team instead.

## "Event … already exists"

Another event already has that number in the same round. Choose another number, or a different round if this is the final of an event with prelims. When adding several events at once, change **First event number** to the number Neo Meet suggests.

## "Couldn't read …" when adding several events

An age group or swim isn't in a form Neo Meet understands. Age groups look like `8&U`, `9-10`, `13&O` or `Open`; swims look like `50 free`, `100 back`, `100 breast`, `100 fly` or `200 IM`. Separate them with commas.

## "Session number … is already used by …"

Another session already has that number. Choose the next free number, or change the other session's number first.

## "The session can't start before warm-up ends"

The times in the session window are in an impossible order. Warm-up must end after it starts, and the session must start after warm-up starts and no earlier than it ends. Leave a time empty if you don't know it yet.

## A session's day is shown in red

The meet's dates were changed after the session was set up, and the session's day is now outside the meet. Click **Edit session** and choose one of the meet's days.

## "… still has … athletes" when deleting a team

A team can only be deleted once it has no athletes. Move them to another team (edit each athlete and choose the new team) or delete them, then delete the team.

## "… swims on a relay for their current team"

An athlete who's on a relay can't change team, because the relay belongs to the old team. Take them off the relay first.

## A warning appears when adding an entry

Warnings point out entries that break the meet's usual rules, such as the wrong age group or a seed time slower than the qualifying time. You can still save the entry. See [Warnings](entries.md#warnings).

## The swimmer I want isn't in the Add entry list

The list leaves out athletes already entered in the event, and those outside the event's age group or gender. Tick **Show all athletes** to see everyone not yet entered. If the athlete isn't there either, add them on the **Athletes** screen first.

## "Can't undo …: the meet has changed since"

The records that change touched were changed in another way afterwards, so undoing it could overwrite newer work. Neo Meet doesn't undo it, and clears the undo history. Make the correction by hand instead.

## "… was deleted in another window, so these changes can't be saved"

You were editing a team, athlete, event or entry while someone deleted it in another Neo Meet window on the same meet. Saving would bring it back, so Neo Meet doesn't. Click **Cancel**. If the deletion was a mistake, use **Edit → Undo** to bring the record back, then edit it again.

## "… swims for …, not …" or "… is already on … in event …"

A relay's swimmers must all swim for the relay's team, and a swimmer can only be on one relay in each event. Take the swimmer off the other relay first, or move them to the right team on the **Athletes** screen.

## "This meet is already open"

Another copy of Neo Meet has this meet open, on this computer or another one sharing the folder. The message says which computer and since when. Close the meet there, then open it again here. Click **Open anyway** only if you're sure it isn't open there any more. See [A meet open in two places](meet-files.md#a-meet-open-in-two-places).

## A swimmer is missing from a heat sheet

The event was seeded before the swimmer was entered, so they aren't in any heat yet. They're listed above the heats as **Not in a heat yet**. Click **Reseed** on the **Heat sheet** tab to place them (see [Seeding: fixing the heats](heat-sheets.md#seeding-fixing-the-heats)).

## "Event … already has results, so its heats can't change"

The event has been swum, so its heats are fixed. Remove its results first if you really need to seed it again.

## "Couldn't read …" when importing entries

The file isn't a Hy-Tek (`.hy3`) or SDIF (`.cl2`, `.sd3`) entry file, or the `.zip` doesn't contain one. Ask the coach to export entries again, as a Hy-Tek entry file or an SDIF file.

## Some entries weren't imported

The import summary lists each one with the reason. Usually the meet doesn't have that event yet: add it and import the file again; entries already imported are only updated. See [Entries that aren't imported](importing.md#entries-that-arent-imported).

## "Automatic backup failed"

Neo Meet couldn't write a backup, for example because the computer's disk is full or the backups folder can't be written to. Your meet is still saved as normal. Neo Meet tells you once and keeps trying every few minutes.

- Free up space on the computer's main disk.
- Make your own copy with **File → Save Copy As…** in the meantime.

## "Couldn't save a backup to the second backup folder"

Neo Meet couldn't write to the [second backup folder](undo-backups.md#a-second-backup-folder). Usually the USB stick or network drive isn't connected, or is full. Backups on this computer are still being made.

- Connect the drive. Neo Meet catches up within the backup interval, without you doing anything.
- To stop using the folder, choose **File → Backup Settings…** and click **Don't use a second folder**.

## Undo is greyed out

There's nothing to undo yet, or an editing window is open. Undo is also cleared when a meet is opened if the meet was changed in a way that makes undoing unsafe (see [Things to know](undo-backups.md#things-to-know)).

## Some letters print as "?"

The font Neo Meet prints with covers Latin (including Central European and Vietnamese), Greek and Cyrillic letters. Names in other scripts, such as Chinese, Japanese or Korean, print with `?` in their place. The names are stored correctly in the meet.

## The print window doesn't appear, or nothing prints

**File → Print or Save as PDF… → Print…** opens your computer's own print window. Check that a printer is installed and set as the default. As a workaround, click **Save as PDF…** and print the PDF from your PDF viewer.

## The user guide doesn't open

<kbd>F1</kbd> opens the guide in your web browser. If nothing happens:

- Check that a default web browser is set up on the computer.
- On laptops, try <kbd>Fn</kbd>+<kbd>F1</kbd>, or use **Help → User Guide**.

## Neo Meet opens without my last meet

Neo Meet reopens the last meet only if the file is still where it was. If it was on a USB stick or network drive, connect it and use **File → Open Recent**.
