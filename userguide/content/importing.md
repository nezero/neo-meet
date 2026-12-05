# Importing entries

Coaches usually send their entries as a file from Hy-Tek Team Manager (or another team program), or as a spreadsheet. Neo Meet reads them, so nobody has to type the entries in.

## Which files

- **`.hy3`**: Hy-Tek's own entry file.
- **`.cl2`** or **`.sd3`**: SDIF, the USA Swimming standard format that most team programs can export.
- **`.zip`**: an entry bundle from Team Manager. Neo Meet uses the `.hy3` inside, or the `.cl2` if there's no `.hy3`.
- **`.csv`**: a spreadsheet saved as CSV, with one individual entry per line (see [Spreadsheet entries](#spreadsheet-entries)).

## Import a file

1. Set up the meet's events first (see [Setting up a meet](meet-setup.md#events), or [import them from Hy-Tek Meet Manager](meet-setup.md#importing-events-from-hy-tek-meet-manager)). Entries are matched to events that are already in the meet.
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

## Spreadsheet entries

Any spreadsheet program can save entries as a CSV file. The first line names the columns, in any order:

```
team,team_name,last_name,first_name,gender,birth_date,event,seed_time,seed_course
AQ,Aqua Comets,Adams,Ava,F,2014-03-02,3,1:05.30,SCY
AQ,Aqua Comets,Adams,Ava,F,2014-03-02,7,NT,
```

| Column | Values |
|---|---|
| team | Team code (required) |
| last_name, first_name | Required |
| gender | `F` or `M` (required) |
| birth_date | `YYYY-MM-DD` or `MM/DD/YYYY` (required) |
| event | The meet's event number (required) |
| seed_time | e.g. `1:05.30`; empty or `NT` for no time (required column) |
| seed_course | Optional: `SCY`, `SCM` or `LCM` (the meet's course if empty) |
| team_name, preferred_name, registration_id | Optional |
| exhibition | Optional: `yes` for an exhibition swim |

A swimmer with several entries has one line per entry. Unlike Hy-Tek and SDIF files, a spreadsheet names the **event number**, so the entry goes into the meet's event with that number (its first round). Save the file as "CSV UTF-8" if names have accents.

### Relays in a spreadsheet

Add a `relay` column and, for the swimmers, `leg1` to `leg4`. A relay's line gives the team, the event number, the seed time and the relay letter, and leaves the swimmer columns empty:

```
team,last_name,first_name,gender,birth_date,event,seed_time,relay,leg1,leg2,leg3,leg4
AQ,,,,,12,2:05.40,A,"Adams, Ava",Mia Baker,Zoe Chen,Ivy Diaz
AQ,,,,,12,NT,B,,,,
```

- Write each swimmer as `Last, First` (in quotes) or `First Last`. Leave the legs empty to enter the relay without swimmers.
- A swimmer is found among the team's swimmers in the same file, or else among the team's swimmers already in the meet. A swimmer who's in neither is left off and listed in the summary, since the file has no birth date to add them with.
- A relay line for an individual event, or a swimmer's line for a relay, isn't imported.

## Importing the same file again

Importing a file twice doesn't add anything twice. Entries that are already in the meet are **updated** with the file's seed time, course and relay swimmers, and the summary says how many. Use this when a coach sends a corrected file. Updated entries keep their heat and lane if the event is already seeded.

## Entries that aren't imported

The summary lists anything that wasn't imported, and why. Common reasons:

- **"no … in this meet"**: the meet has no event for that swim. Add the event, then import the file again.
- **"no birth date in the file"**: a new swimmer needs a birth date to work out their age. Add the swimmer by hand, or ask the coach for a complete file.
- **"left off relay"**: the swimmer is on another team, or already on another relay in that event.

> **Note:** Neo Meet reads entries only. Importing results, and exporting files for other programs, are planned.
