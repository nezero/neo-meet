# Setting up a meet

This page covers creating a meet and adding its teams, athletes and events. To enter swimmers in events, see [Entries](entries.md).

Every change is saved to the meet file as soon as you click **Save**. There's no separate save step.

> **Warning:** There's no undo yet. Deleting a team, athlete, event or entry can't be reversed. Before a big change, use **File → Save Copy As…** to keep a backup (see [Meet files](meet-files.md#making-a-copy)).

## Working in the editing windows

Every add and edit window works the same way:

- Press <kbd>Enter</kbd> in any text box, or click **Save**, to save.
- Press <kbd>Esc</kbd>, or click **Cancel**, to close without saving.
- If something is missing or wrong, the box is outlined in red with a short explanation underneath, and nothing is saved. Fix it and save again.

## Create a new meet

1. Choose **File → New Meet…** (<kbd>Ctrl</kbd>+<kbd>N</kbd>, or <kbd>⌘</kbd>+<kbd>N</kbd> on a Mac). You can also click **New meet…** on the welcome screen.
2. Pick a folder and a file name, for example `Spring Open`, and click **Save**.
3. Neo Meet creates `Spring Open.neomeet` and opens **Meet setup**. The meet is named after the file and starts today. Change anything you need and click **Save**.

## Meet setup

To change the meet's settings later, go to the **Meet** screen and click **Edit meet**.

![The Meet setup window](images/app/meet-dialog.png)

| Setting | What it means |
|---|---|
| Meet name | Printed at the top of heat sheets and results. |
| Start date, End date | Type dates as `YYYY-MM-DD`, for example `2026-12-12`. Leave **End date** empty for a one-day meet. |
| Age-up date | The date used to work out each athlete's competition age. Leave it empty to use the start date. See [Age-up date](main-window.md#age-up-date). |
| Course | **SCY** short course yards (25 yd), **SCM** short course meters (25 m) or **LCM** long course meters (50 m). |
| Lanes | Number of lanes in the pool, from 1 to 12. |
| Lanes not used | Lanes to leave empty when seeding, separated by commas, for example `1, 8`. |
| Lane numbering | Whether the pool's lanes are numbered from 1 or from 0. |
| Individual events per athlete | The most individual events one athlete may enter. Leave it empty for no limit. Relays don't count. |

> **Note:** If you change the course after entries have been made, existing seed times keep the course they were swum in. For example, after changing a yards meet to long course, a seed time of 1:05.00 is still treated as a yards time and converted for seeding. Qualifying times are not converted, so check them after changing the course.

## Teams

Go to the **Teams** screen.

- **Add a team:** click **Add team**, type a **Code** and **Team name**, and optionally a **Region (LSC)**.
- **Edit a team:** click the team, or the pencil button on its row.
- **Delete a team:** click the bin button on its row.

The team code is the short abbreviation printed on heat sheets, such as `AQ`. It can be up to 6 characters with no spaces, and each team needs a different code (capital letters don't matter: `aq` and `AQ` count as the same).

A team that still has athletes can't be deleted. Move its athletes to another team or delete them first. Deleting a team also deletes its relay entries.

## Athletes

Go to the **Athletes** screen.

- **Add an athlete:** click **Add athlete**.
- **Edit an athlete:** click the athlete, or the pencil button on their row.
- **Delete an athlete:** click the bin button on their row.

![Adding an athlete, with the missing fields highlighted](images/app/athlete-dialog-errors.png)

| Field | Notes |
|---|---|
| First name, Last name | Required. |
| Preferred name | Optional. Used instead of the first name on heat sheets, for example `Liz` for Elizabeth. |
| Registration ID | Optional. The athlete's membership number with the governing body. |
| Gender | **F** or **M**. |
| Birth date | `YYYY-MM-DD`. Once you've typed it, the window shows the athlete's age on the age-up date. |
| Team | Type part of the code or name to narrow the list, then click the team. |

The list on the Athletes screen shows how many individual events each athlete is entered in.

**Moving an athlete to another team** moves their individual entries with them. If the athlete swims on a relay, take them off the relay first.

**Deleting an athlete** also deletes their individual entries and takes them off any relay. The confirmation tells you how many entries are affected.

## Events

Go to the **Events** screen.

- **Add an event:** click **Add event** above the event list. The new event is numbered after the last one, and is selected when you save it.
- **Edit an event:** select it and click **Edit event**.
- **Delete an event:** select it and click **Delete event**. Its entries and any results are deleted too.

![Adding an event. The line at the bottom shows the event name as it will appear.](images/app/event-dialog.png)

| Field | Notes |
|---|---|
| Event number | Each event number can be used once per round. Prelims and finals of the same event share a number. |
| Distance | In the meet's course. It must be a whole number of pool lengths: multiples of 25 in a 25 yd or 25 m pool, of 50 in a 50 m pool. A relay distance must split into four equal legs. |
| Type | **Individual** or **Relay**. You can't switch an event between the two once it has entries. |
| Stroke | Freestyle, Backstroke, Breaststroke, Butterfly or IM. For relays the choices are Freestyle Relay, Medley Relay and so on. An individual medley must be at least 100. |
| Gender | **Girls / Women**, **Boys / Men** or **Mixed**. Whether the name says Girls or Women depends on the age group (see [How event names are built](main-window.md#how-event-names-are-built)). |
| Minimum age, Maximum age | Leave **Minimum age** empty for "& Under" events, **Maximum age** empty for "& Over", and both empty for an open event. |
| Round | Timed Finals, Preliminaries, Semi-Finals, Finals or Swim-off. |
| Qualifying time | Optional. Entries slower than this time get a warning (see [Entries](entries.md#warnings)). Type it like `1:05.39`. |

As you fill in the window, the line **Shown as:** at the bottom shows the event's full name.
