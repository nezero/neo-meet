# Meet files

Each meet is stored in **one file** ending in `.onemeet`. The file holds everything about the meet: setup, teams, athletes, events, entries and results.

## Saving happens automatically

There's no Save command for the meet. Every change is written to the meet file as soon as you click **Save** in an editing window. If the laptop loses power or One Meet closes unexpectedly, everything up to the last change is kept.

## Creating a meet

Choose **File → New Meet…**, then pick a folder and a file name. One Meet adds the `.onemeet` extension for you, creates an empty meet and opens **Meet setup**. See [Setting up a meet](meet-setup.md).

To practise, choose **File → New Meet from Sample Data…** instead. It creates a meet with made-up teams, athletes, events and entries.

### Next year's meet

To run the same meet again, open this year's meet and choose **File → New Meet from This One…**. Type the new meet's name and start date (One Meet suggests the same weekday a year later, with the year in the name moved on), click **Choose file…** and pick where to save it.

![Starting next year's meet](images/app/next-meet-dialog.png)

The new meet gets this meet's settings, events (in the same order, with the same numbers), sessions, [records](records.md) and [time standards](standards.md). The meet's end date, age-up date and session days move with the start date; an age-up date of December 31 stays December 31. Teams, athletes, entries and results aren't copied, so it's ready for new entries. This year's meet isn't changed.

One Meet won't overwrite an existing file. If you pick a name that's already taken, you'll see a message. Choose a different name.

## Opening a meet

You can open a meet in any of these ways:

- Choose **File → Open…** and pick the `.onemeet` file.
- Choose **File → Open Recent** and pick the meet. One Meet remembers your last eight meets.
- On the welcome screen, click a meet under **Recent meets**.
- Double-click the file in File Explorer, Finder or your file manager.

When you start One Meet, it reopens the meet you used last.

## Saving under a new name or in a new place

**File → Save As…** (<kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>S</kbd>) saves the open meet as a new file and **carries on working in the new file**. Use it to rename a meet, or to move it, for example from the Downloads folder to the club's meets folder.

- Everything comes along: the change history and the list of changes you can undo.
- The file at the old place is **not deleted**. It stays exactly as it was when you chose Save As, so you can delete it yourself once you're happy. Both files appear under **File → Open Recent**.
- From now on, [automatic backups](undo-backups.md#automatic-backups) are made under the new name. The backups of the old file stay where they were.
- One Meet won't overwrite an existing file. Choose a name that isn't used yet.

## Making a copy

**File → Save Copy As…** writes a complete copy of the open meet to a new file. You keep working in the original.

Use it to:

- take your own **backup** before a big change, such as reseeding a session (One Meet also makes [automatic backups](undo-backups.md#automatic-backups)),
- send the meet to someone else,
- keep a snapshot of the meet at the end of each day.

You can make a copy at any time, even in the middle of a session.

## A meet open in two places

A meet should only be open in one copy of One Meet at a time. If two copies change the same file, for example on two laptops sharing a network folder, changes can be lost.

While a meet is open, One Meet keeps a small hidden file next to it, named like `.Winter Invite.onemeet.lock`, saying which computer has it open and since when. If you open a meet that's open somewhere else, One Meet tells you where and asks before opening it:

- **Cancel** leaves it alone. Close it on the other computer first, then open it here.
- **Open anyway** opens it regardless. Only do this if you're sure it's no longer open there.

The lock file disappears when the meet is closed. If One Meet or the computer crashes, the file may be left behind, but it no longer counts as open, so the meet opens normally next time. You can ignore the file, or delete it while the meet is closed.

To see the same meet on two screens of one computer, use **Window → New Window** instead (see [Several windows](main-window.md#several-windows)).

## Moving a meet to another laptop

1. Close the meet (**File → Close Meet**) or quit One Meet.
2. Copy the `.onemeet` file to a USB stick, a network drive or cloud storage.
3. On the other laptop, open the file in One Meet.

> **Warning:** Don't let two people work on copies of the same meet and expect the changes to merge. Each copy is separate. Choose one laptop as the main computer for the meet.

## Opening meets from older versions

When you open a meet created by an older version of One Meet, it's upgraded to the current format automatically. Before upgrading, One Meet saves a copy of the original next to it, named like `Winter Invite.v1.onemeet`. You can delete that copy once you're happy with the upgrade.

A meet saved by a **newer** version of One Meet can't be opened by an older version. One Meet tells you to update and leaves the file untouched.

## Automatic backups

One Meet also backs up the open meet automatically, on this computer. See [Undo and backups](undo-backups.md#automatic-backups).

## Change history

Every meet file keeps a complete history of every change made to it: what was done, when, and on which computer. For example, "Add team NM (Neo Mariners)" at 09:14:02, or "Remove Baker, Mia from event 7" at 09:20:45. The history is saved together with each change, so it's always complete, and it can't be edited.

The history makes it possible to:

- see exactly what happened to a meet, for example when a swimmer has gone missing from an event,
- rebuild the meet as it was at any earlier moment, for example just before a mistake.

### Looking at the history

Choose **File → Change History…**.

![The change history](images/app/history-dialog.png)

- The list on the left has every action, newest first, with its time and where it was made (for example "One Meet 1.0.0 on CLUB-LAPTOP"). Type in **Search actions** to find one, such as an athlete's name.
- Click an action to see exactly what it changed on the right: each entry, result or record, with names, seed times, heats and lanes.

### History of one athlete or entry

To see only what happened to one swimmer, select them on the **Athletes** screen and click **History** in their details. It lists every action that changed the athlete, or any entry or result of theirs (individual, relay leg or alternate, including entries deleted since), newest first, with its time and computer, and what it changed.

For one entry, click **History** on its row in an event's **Entries** tab. Use these to answer questions like "who scratched this swimmer, and when?"

### Going back to an earlier point

Select the last action you want to keep and click **Save a copy as it was after this…**. Choose where to save it. One Meet writes the meet exactly as it was right after that action to a **new file** and opens it. The meet you had open isn't changed, so nothing is lost if you pick the wrong point.

Looking at the history never changes the meet file.

Things to know:

- **The history stays in the file.** Anyone you give the meet file to, or a copy made with **Save Copy As**, receives the history too. That includes details of athletes you've since deleted, such as names and birth dates. The file also holds the list of changes you can [undo](undo-backups.md#undo-and-redo), which can include deleted records too.
- **The file grows a little with each change.** A whole meet's history is typically a few megabytes at most.
- A meet created before change history existed starts its history the first time it's opened in this version. That first entry is called "History started" and records the meet as it was then.

## Closing a meet

**File → Close Meet** closes the meet and returns to the welcome screen. Nothing is lost when you close.
