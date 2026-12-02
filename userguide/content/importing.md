# Importing entries

Coaches usually send their entries as a file from Hy-Tek Team Manager (or another team program). Neo Meet reads them, so nobody has to type the entries in.

## Which files

- **`.hy3`**: Hy-Tek's own entry file.
- **`.cl2`** or **`.sd3`**: SDIF, the USA Swimming standard format that most team programs can export.
- **`.zip`**: an entry bundle from Team Manager. Neo Meet uses the `.hy3` inside, or the `.cl2` if there's no `.hy3`.

## Import a file

1. Set up the meet's events first (see [Setting up a meet](meet-setup.md#events)). Entries are matched to events that are already in the meet.
2. Choose **File → Import Entries…** (<kbd>Ctrl</kbd>+<kbd>I</kbd>) and pick the file.
3. Neo Meet shows what the file would change before saving anything:

   ![What an import will change](images/app/import-dialog.png)

4. Click **Import**, or **Cancel** to leave the meet as it is.

The whole import is one change, so <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes it in one go.

## How entries are matched

- **Teams** are matched by team code. A team the meet doesn't have yet is added.
- **Swimmers** are matched by their registration number (for example their USA Swimming ID), or else by first name, last name and birth date. Capital letters don't matter. A swimmer the meet doesn't have yet is added to their team.
- **Events** are matched by gender, age group, distance and stroke. If the meet has more than one matching event, the event number in the file decides. Entries always go into the first round (timed finals or prelims), never straight into a final.
- **Seed times** keep their course: a long course time in a short course meet is stored as long course and converted for seeding.
- **Relays** come in with their team, letter and seed time, and with their swimmers if the file lists them. A swimmer from another team, or already on another relay in the same event, is left off.

## Importing the same file again

Importing a file twice doesn't add anything twice. Entries that are already in the meet are **updated** with the file's seed time, course and relay swimmers, and the summary says how many. Use this when a coach sends a corrected file. Updated entries keep their heat and lane if the event is already seeded.

## Entries that aren't imported

The summary lists anything that wasn't imported, and why. Common reasons:

- **"no … in this meet"**: the meet has no event for that swim. Add the event, then import the file again.
- **"no birth date in the file"**: a new swimmer needs a birth date to work out their age. Add the swimmer by hand, or ask the coach for a complete file.
- **"left off relay"**: the swimmer is on another team, or already on another relay in that event.

> **Note:** Neo Meet reads entries only. Importing results, and exporting files for other programs, are planned.
