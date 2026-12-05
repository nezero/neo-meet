# The main window

When a meet is open, the bar on the left switches between the main screens: **Meet**, **Events**, **Sessions**, **Run**, **Scores**, **Athletes** and **Teams**. **Help** at the bottom of the bar (or <kbd>F1</kbd>) opens the part of this guide about the screen you're on. The window title shows the name of the open meet file.

## Command palette

Press <kbd>Ctrl</kbd>+<kbd>K</kbd> (<kbd>⌘</kbd>+<kbd>K</kbd> on a Mac), or choose **Edit → Command Palette…**, to do anything from the keyboard. Start typing, and the list shows what matches:

![The command palette after typing "girls 11"](images/app/command-palette.png)

- **Commands**: add an event, athlete, team or session; seed events; edit meet setup; import, print, Save As, undo and redo; open the user guide.
- **Screens**: "Go to Run", "Go to Scores"…
- **Every event, athlete, team and session**: pick one to jump straight to it (an athlete or team opens for editing).

Type any words in any order: `girls free 100` finds Girls 11-12 100 Yard Freestyle, and `rt maya` finds Maya on team RT. Use <kbd>↑</kbd> and <kbd>↓</kbd> to choose, <kbd>Enter</kbd> to run it, and <kbd>Esc</kbd> to close. Commands that have a shortcut show it, so you can learn them as you go. For the full list, choose **Help → Keyboard Shortcuts**.

## Several windows

To see two screens at once, for example the **Events** screen on one monitor and **Athletes** on another, choose **Window → New Window** (<kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>N</kbd>). The new window shows the same meet, and its title has a number, such as **Spring Invitational.onemeet (2) — One Meet**.

- A change made in one window shows up in the others straight away.
- **Edit → Undo** in any window undoes the meet's last change, whichever window it was made in. The **Undo** button that appears after a deletion only undoes that deletion, and does nothing once something else has changed since.
- While an editing window is open in one window, Undo and Redo are switched off in all of them.
- Opening or closing a meet does it in every window.
- **Window → Close Window** closes just that window. Closing the last window quits One Meet.

> **Note:** If two windows edit the same record at the same time, the one saved last wins. If you edit something that was deleted in another window, One Meet won't save it, so the deleted record doesn't come back by accident (see [Troubleshooting](troubleshooting.md#-was-deleted-in-another-window-so-these-changes-cant-be-saved)).

## Preferences

**File → Preferences…** sets how One Meet works on this computer. The settings aren't saved in the meet file, so another laptop running the same meet keeps its own.

| Preference | Choices |
|---|---|
| Names | **Last, First** (`Adams, Ava`) or **First Last** (`Ava Adams`): how swimmers are named on screen, heat sheets, results and labels. A preferred name is used instead of the first name. Lists stay sorted by last name. |
| Dates | **2026-12-31** (year-month-day), **12/31/2026** (month/day/year) or **31/12/2026** (day/month/year): how dates are typed and shown on screen, heat sheets, results and labels. Until you choose, it's the usual one where the computer is set up (month first in the United States). See [Typing dates](#typing-dates). |
| Colours | **Like this computer**, **Light** or **Dark** |
| New meets: Course, Lanes | The course and number of lanes a new meet starts with (see [Create a new meet](meet-setup.md#create-a-new-meet)) |

Changes apply straight away, in every window.

### Typing dates

Type dates in the style chosen in **Preferences**, for example `12/31/2026` with month first. One-digit days and months are fine (`3/7/2026`), and `-` or `.` work instead of `/`. A date written year first, like `2026-12-31`, always works whatever the style. Years need all four digits.

Or click the calendar button at the end of any date box to pick the date from a calendar. Use the arrows to change month, or click the year to jump to another one, then click the day and **OK**.

![Picking a birth date from the calendar](images/app/date-picker.png)

Spreadsheet (CSV) files you import keep their own date forms (see [Importing entries](importing.md)).

## Welcome screen

When no meet is open, the welcome screen offers:

![The welcome screen](images/app/welcome.png)


- **New meet…** to create an empty meet (see [Setting up a meet](meet-setup.md)),
- **Open meet…** to choose a `.onemeet` file,
- **Try One Meet with sample data…** to create a practice meet (see [Your first meet](first-meet.md)),
- **Recent meets**, your last eight meets with the folder each one is in.

## Meet

An overview of the open meet. Click **Edit meet** to change its settings (see [Meet setup](meet-setup.md#meet-setup)), **Records** to keep the records swimmers try to beat (see [Records](records.md)), **Time standards** for the cuts swims are measured against (see [Time standards](standards.md)), or **Check meet** to look for mistakes (see [Checking the meet](#checking-the-meet)).

![The Meet screen](images/app/meet.png)

| Item | Meaning |
|---|---|
| Name and dates | The meet name and its first and last day |
| Course | `SCY` short course yards, `SCM` short course meters, or `LCM` long course meters |
| Lanes | Number of lanes used for seeding |
| Teams, Athletes, Events, Sessions, Entries | How many of each the meet contains |
| Age-up date | The date competition ages are worked out on |
| Lanes used | The lanes swimmers are seeded into |
| Individual events per athlete, per day; Relays per athlete; Events in all per athlete | The entry limits, if there are any |
| Automatic backup | When the meet was last backed up on this computer, and in the second backup folder if you use one (see [Undo and backups](undo-backups.md)) |

### Checking the meet

**Check meet** looks through the whole meet and lists anything worth a look:

- athletes who appear twice (same name; it says whether the birth dates match too);
- two swimmers in the same heat and lane, or heats using a lane the pool no longer uses;
- swimmers entered outside an event's age group or gender, mixed relays that aren't two women and two men, and athletes over the individual-event limit or the limit of events in all;
- events without entries, events not in a session (once the meet has sessions), and sessions outside the meet dates.

The list updates as you fix things. Nothing is changed for you, except when you merge duplicates.

**Merging duplicates.** Click **Merge…** next to an athlete who appears twice, choose which record to keep, and click **Merge**. The other record's entries, results and relay places move to the one you keep, along with a preferred name or registration number it didn't have, and the other record is deleted. If both were entered in the same event, the kept record's entry stays. Athletes of different genders can't be merged. It's one change, so <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes it.

## Events

The list on the left shows every event in order. For example:

`#7  Girls 11-12 100 Yard Breaststroke  14`

That's the event number, the event name, and the number of swimmers entered.

Select an event to see it on the right:

- **Entries** lists everyone entered. Add, change and remove entries here (see [Entries](entries.md)).
- **Heat sheet** shows the heats and lanes (see [Heat sheets and seeding](heat-sheets.md)).

**Add event**, **Edit event** and **Delete event** are described in [Setting up a meet](meet-setup.md#events). **Print…** under the event list prints the selected event: its results, or its heat sheet before it's swum (see [Printing one event](printing.md#printing-one-event)). Once the meet has sessions, the line under the event's name also says which session it's in.

### Purging results, seeding or entries

To start events again, for example after a practice run or a test with made-up results, click **Purge…** under the event list (or find **Purge results, seeding or entries…** in the [command palette](#command-palette)). Choose:

- **Events:** the selected event, one session, or the whole meet.
- **Remove:**
  - **Results** removes every result, scratches included. The heats stay.
  - **Results and seeding** also removes the heats, as before seeding.
  - **Entries** deletes the entries, with their results and heats. The athletes stay.

The line at the bottom says what will be removed. Purged events are no longer [official](run.md#official-results). It's one change, so <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes it. Finals already seeded from purged prelims keep their swimmers.

## Sessions

Lists the meet's sessions in order, each with its day, start time and number of events. Select a session to see its events in swimming order, and to add, reorder or remove them (see [Sessions](meet-setup.md#sessions)).

### How event names are built

Event names follow the usual convention: gender, age group, distance, unit, then stroke.

- Youth age groups use **Girls** and **Boys**. Open and adult events use **Women** and **Men**. Events open to everyone use **Mixed**.
- Age groups read like `8 & Under`, `11-12`, `15 & Over`. Open events leave the age group out.
- The individual medley is shown as **IM**. Relays are shown as **Freestyle Relay** or **Medley Relay**.

## Run

Where results are typed in on meet day, heat by heat, with places worked out as you go. See [Running the meet](run.md).

## Scores

Team standings under the meet's scoring, for the whole meet or one gender or age group, updated as results come in. See [Team scores](scores.md).

## Athletes

Lists every athlete in the meet, sorted by last name. Use **Add athlete**, or the pencil button on a row to edit an athlete (see [Athletes](meet-setup.md#athletes)). **Entry grid** enters swimmers in events from the keyboard (see [Entry grid](entries.md#entry-grid)).

Click an athlete to see their details on the right: team, age and birth date, and every event they're in, individually or on a relay (with their leg, or **Alternate**), in swimming order. For each swim it shows the seed time, heat and lane once seeded, and the result, place and team points once swum. Under a swim's result it shows how much time was dropped from the seed time (`−1.23 from seed`), the hardest [time standard](standards.md) achieved and any [record](records.md) broken. **Standards achieved** at the top counts the athlete's individual swims by standard. **Edit** opens the athlete for editing, and **History** lists every change made to them and their entries (see [History of one athlete or entry](meet-files.md#history-of-one-athlete-or-entry)).

### Adding a swimmer to an event, or taking them out

In an athlete's details:

- **Add to event…** lists the individual events the athlete fits and isn't in yet (choose **Every event** to see all of them). Click an event, type the **Seed time** (or leave it empty for `NT`), and click **Add**. The window shows the same [warnings](entries.md#warnings) as the entry window.
- **Remove** on a swim takes the athlete out of that event. An **Undo** button appears straight away.

If the event has already been seeded, adding or removing a swimmer **clears its seeding**, so it can be seeded again with the right swimmers. Seed it again before printing the heat sheet. The window says so before you add anyone.

Some swims can't change this way:

- Once an event has been swum (it has results), its heats stay. A swimmer added then isn't in a heat yet: put them in an empty lane on the event's **Heat sheet**.
- A swim with a result has no **Remove** button. Scratch it, or delete the result on the **Run** screen first.
- Relays are changed on the relay entry, and [official](run.md#official-results) events can't change at all.

The [entry grid](entries.md#entry-grid) follows the same rule: entering a swimmer in a seeded event, or taking them out, clears its seeding. Changing only a seed time doesn't.

![The Athletes screen](images/app/athletes.png)

| Column | Meaning |
|---|---|
| Name | Last name, then first name (or preferred name if one is set) |
| Gender | `F` or `M` |
| Age | The athlete's age on the meet's **age-up date** (see below) |
| Team | Team code |
| Events | Number of individual events the athlete is entered in |

Type in **Search name or team** to filter the list. The search matches first, last and preferred names, and team codes and names. Capital letters don't matter. The count above the list shows how many athletes match.

### Age-up date

An athlete's competition age is their age on the meet's age-up date, not today's date. The age-up date is usually the first day of the meet, and that age decides which age-group events they can enter.

An athlete born on 29 February becomes a year older on 1 March in years that aren't leap years.

## Teams

Lists each team with its code, full name, region (LSC) and number of athletes. Use **Add team**, or click a team to edit it (see [Teams](meet-setup.md#teams)).

![The Teams screen](images/app/teams.png)
