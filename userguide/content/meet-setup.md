# Setting up a meet

This page covers creating a meet and adding its teams, athletes, events and sessions. To enter swimmers in events, see [Entries](entries.md).

Every change is saved to the meet file as soon as you click **Save**. There's no separate save step.

> **Tip:** Changed or deleted something by mistake? Press <kbd>Ctrl</kbd>+<kbd>Z</kbd> (<kbd>⌘</kbd>+<kbd>Z</kbd> on a Mac) to undo it. See [Undo and backups](undo-backups.md).

## Working in the editing windows

Every add and edit window works the same way:

- Press <kbd>Enter</kbd> in any text box, or click **Save**, to save.
- Press <kbd>Esc</kbd>, or click **Cancel**, to close without saving.
- If something is missing or wrong, the box is outlined in red with a short explanation underneath, and nothing is saved. Fix it and save again.

## Create a new meet

1. Choose **File → New Meet…** (<kbd>Ctrl</kbd>+<kbd>N</kbd>, or <kbd>⌘</kbd>+<kbd>N</kbd> on a Mac). You can also click **New meet…** on the welcome screen.
2. Pick a folder and a file name, for example `Spring Open`, and click **Save**.
3. One Meet creates `Spring Open.onemeet` and opens **Meet setup**. The meet is named after the file and starts today, with the course and number of lanes set in **File → Preferences…** (see [Preferences](main-window.md#preferences)). Change anything you need and click **Save**.

## Meet setup

To change the meet's settings later, go to the **Meet** screen and click **Edit meet**.

![The Meet setup window](images/app/meet-dialog.png)

| Setting | What it means |
|---|---|
| Meet name | Printed at the top of heat sheets and results. |
| Start date, End date | Type dates in your [date style](main-window.md#typing-dates), or pick them with the calendar button. Leave **End date** empty for a one-day meet. |
| Meet type | **Other**, **Age group**, **Senior / open**, **High school**, **College** or **Masters**. Choosing one fills in its typical rules (see [Meet types](#meet-types)). In a Masters meet, a relay's age group is for its four swimmers' ages added up (see [Masters meets](#masters-meets)). |
| Age-up date | The date used to work out each athlete's competition age. Leave it empty to use the start date (December 31 of the meet's year for Masters). See [Age-up date](main-window.md#age-up-date). |
| Course | **SCY** short course yards (25 yd), **SCM** short course meters (25 m) or **LCM** long course meters (50 m). |
| Lanes | Number of lanes in the pool, from 1 to 12. |
| Lanes not used | Lanes to leave empty when seeding, separated by commas, for example `1, 8`. |
| Lane numbering | Whether the pool's lanes are numbered from 1 or from 0. |
| Team scoring | How team points are counted: 16 places, 8 places, dual meet, college dual meet, or none. See [Team scores](scores.md). |
| High-point relays | With team scoring: **Relays don't count** towards [high-point awards](scores.md#high-point-awards), or each relay swimmer gets **a quarter of the points** or **all the points**. |
| High-point age groups | With team scoring, optional: the age groups of the high-point awards, like `8&U, 9-10, 11-12`. Leave empty to use the events' age groups. |
| Entry fees | Optional: per individual entry, per relay, per athlete (once for each athlete with an entry or relay place) and per team (once for each team with an entry), with the currency symbol to print. Used for [invoices](printing.md#invoices). |
| Entry deadline, Late fee per entry | Optional. Entries made after the deadline day are marked **late** and charged the late fee on top (see [Late entries](entries.md#late-entries)). The deadline can't be after the meet starts. |
| Entry limits: Individual events | The most individual events one athlete may enter in the whole meet. Relays don't count. |
| Entry limits: Per day | The most individual events one athlete may swim on any one day. Only events in a [session](#sessions) count, because the session gives the event its day. |
| Entry limits: Relays | The most relays one athlete may swim a leg of. Being an alternate doesn't count. |
| Entry limits: Events in all | The most events one athlete may swim, individual events and relays together (high school: four). Prelims and finals of one event count once, and being a relay alternate doesn't count. |

Leave a limit empty for no limit. Going over a limit gives a warning, not an error (see [Warnings](entries.md#warnings)).

> **Note:** If you change the course after entries have been made, existing seed times keep the course they were swum in. For example, after changing a yards meet to long course, a seed time of 1:05.00 is still treated as a yards time and converted for seeding. Qualifying times are not converted, so check them after changing the course.

## Meet types

Choosing a meet type fills in the rules such meets usually have. They're a starting point: every rule stays editable, so check them against your meet's own rules before saving.

| Meet type | Team scoring | Entry limits | Other |
|---|---|---|---|
| Other | Unchanged | Unchanged | Choosing it changes nothing |
| Age group | 16 places | 3 individual events per day | |
| Senior / open | 16 places | None | |
| High school | Dual meet (6-4-3-2-1, relays 8-4-2) | 2 individual events, 4 events in all | |
| College | 16 places (20-17-16…) | None | |
| Masters | Unchanged | None | Relay age groups by summed age, ages on December 31 (see [Masters meets](#masters-meets)) |

Changing to or from Masters puts the age-up date back to its default. The meet type is shown on the **Meet** screen.

## Masters meets

Choose **Masters** as the [meet type](#meet-types) for a Masters meet:

- Ages are taken on **December 31** of the meet's year, unless you type another age-up date.
- Individual events use age groups as usual (for example 25-29 or 30-34).
- **Relay** age groups are for the four swimmers' ages added up: give relay events age groups such as 72-99, 100-119, 120-159, 160-199, 200-239 and so on, or 18 and over. Every relay swimmer must be at least 18.
- A relay whose four swimmers' ages add up to a number outside its age group gets a warning in the entry window, and **Check meet** lists it.

## Teams

Go to the **Teams** screen.

- **Add a team:** click **Add team**, type a **Code** and **Team name**, and optionally a **Region (LSC)** and contact details: the **Coach** (or whoever handles entries), their **Email** and **Phone**. The contact details are printed on the team's invoice and entry list.
- **Edit a team:** click the team, or the pencil button on its row.
- **Delete a team:** click the bin button on its row.

The team code is the short abbreviation printed on heat sheets, such as `AQ`. It can be up to 6 characters with no spaces, and each team needs a different code (capital letters don't matter: `aq` and `AQ` count as the same).

**Dual meet lanes.** For a dual meet, type the lanes the team swims in, such as `2, 4, 6` for the home team and `1, 3, 5` for the visitors. Every event's first round is then seeded by team instead of by time: see [Dual meet lanes](heat-sheets.md#dual-meet-lanes). A lane can belong to one team only, and must be a lane the pool uses. Leave it empty to seed by time.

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
| Birth date | In your [date style](main-window.md#typing-dates), or picked from the calendar. Once you've typed it, the window shows the athlete's age on the age-up date. |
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
| Round | Timed Finals, Preliminaries, Semi-Finals, Finals or Swim-off. For prelims and finals, see [Prelims and finals](finals.md). |
| Finals | Finals only: **A final**, **A and B finals** or **A, B and C finals**. |
| Bonus heat | Finals only: **No bonus heat**, or **Bonus heat for the next fastest** swimmers after the finalists, swum first for a time only (see [Bonus heat](finals.md#bonus-heat)). |
| Heat order | Timed finals and prelims: **Slowest heat first** (usual) or **Fastest heat first** (heat 1 is the fastest, as often in distance events). See [Seeding rules](heat-sheets.md#seeding-rules). |
| Exhibition swims | Timed finals and prelims: **Seeded by time**, or **In the slowest heats** whatever their seed time. |
| Circle seeding | Timed finals and prelims: **As chosen when seeding**, **Never**, or always circle-seed the fastest 1 to 4 heats. |
| Seed by age group | Individual timed finals and prelims, optional: age groups like `13-14, 15&O`, each seeded into heats of its own. |
| Mixed results | Mixed timed finals: **Placed together**, or **Girls and boys placed separately** (for a relay, **Women's, men's and mixed relays placed separately**; a [combined event](#combined-events)). |
| Results by age group | Timed finals, optional: age groups like `9-10, 11-12`, each placed and scored on its own (a [combined event](#combined-events)). In a Masters relay, these are summed ages like `72-99, 100-119`. |
| Lanes not used | Optional: lanes this event leaves empty, like `1, 8`. |
| Lanes | **Every lane**, or **Every other lane** (the centre lane and every second one from it). |
| Team points | **Normal points**, **Doesn't score** or **Double points** for this event (see [Team scores](scores.md#how-points-are-worked-out)). |
| Check-in | **Swimmers must check in to be seeded** for positive check-in (see [Positive check-in](entries.md#positive-check-in)), or **No check-in**. |
| Qualifying time | Optional. Entries slower than this time get a warning (see [Entries](entries.md#warnings)). Type it like `1:05.39`. |
| Slower than | Individual events, optional: a cut-off for events meant for slower swimmers, such as a B-C meet. Entries at or under this time get a warning. It must be faster than the qualifying time. Heat sheets, psych sheets and results print it under the event's name. |

As you fill in the window, the line **Shown as:** at the bottom shows the event's full name. When you save, the new event is selected in the list, which scrolls to show it.

### Combined events

In a combined event, several age groups or both genders swim together in the same heats but are placed and scored separately, as if each were an event of its own. Small meets do this to save time, and Masters meets do it in every event: one **Women 18 & Over 50 Free**, placed in five-year age groups.

To make one, add a single event that covers everyone who swims it (for example **Mixed**, ages 9 to 12), then:

- choose **Girls and boys placed separately** under **Mixed results**, and/or
- type the age groups under **Results by age group**, like `9-10, 11-12`. Each must be within the event's ages, and they mustn't overlap.

The line at the bottom of the window lists the groups, such as **Girls 9-10, Boys 9-10, Girls 11-12, Boys 11-12**. Then:

- Each swimmer is placed in the group of their gender and age on the age-up date. The **Run** screen and printed results list each group with its own places, and award labels name the group (**1st place · Girls 9-10**).
- Each group scores team points as if it were an event; the **Scores** screen and the **Team Scores** printout count it under that group's gender and age group.
- Records and time standards are those of the swimmer's group (Girls 9-10 50 Fly, not Mixed 9-12).
- A swimmer who fits no group (a 13-year-old in a 9-12 event with groups `9-10, 11-12` only) is listed last and not placed.

Only timed finals can be combined. To give each group its own heats as well, also fill in **Seed by age group** (individual events).

#### Combined relays

Relays can be combined too:

- A relay's age is its **oldest swimmer's** age, or in a [Masters meet](#masters-meets) the swimmers' **summed age**. So a Masters **Mixed 72 & Over 200 Free Relay** with groups `72-99, 100-119, 120-159…` places each relay with those of the same summed-age group.
- With **Women's, men's and mixed relays placed separately**, four women make a women's relay, four men a men's relay, and anything else a mixed relay.
- A relay is placed in its group once all four swimmers are named. Until then, it's listed last under **Not all swimmers named, or in no group (not placed)**.
- Each group scores relay points.

### Adding several events at once

Most meets swim the same strokes for every age group. Instead of adding them one by one, click **Add several…** under the event list.

![Adding girls' and boys' butterfly for three age groups in one go](images/app/event-series-dialog.png)

| Field | Notes |
|---|---|
| Genders | Tick one or more. Girls and boys events alternate, girls first. |
| Age groups | Separated by commas: `8&U` (8 & under), `9-10`, `13&O` or `15+` (& over), a single age like `10`, or `Open`. |
| Type | **Individual** or **Relay**, for all of them. |
| Swims | Separated by commas: a distance and a stroke, e.g. `50 free, 100 back, 100 breast, 100 fly, 200 IM`. For relays, `200 free` or `200 medley`. Add the word `relay` to mix relays into individual events, e.g. `200 medley relay, 200 free, 200 IM`. Each distance is checked against the pool, as for a single event. |
| Round | The same round for all of them. |
| Results by age group | Timed finals, optional: makes them [combined events](#combined-events) placed in these age groups, like `25-29, 30-34`. Each event gets the groups within its own ages. When you add individual events and relays together, only the individual events get them. |
| First event number | The new events are numbered from here, one after another. It starts after the last event. |
| Numbering | **Stroke by stroke** numbers every age group's 50 free, then every age group's 100 back, and so on. **Age group by age group** numbers all of 8 & under's events, then all of 9-10's, and so on. |
| Add to session | Optional. The new events go at the end of that session. |

#### Typical programs

When the meet has a [meet type](#meet-types) other than **Other**, the top of the window offers that type's typical program. Click a part, such as **10 & under** and **11 & over** for an age-group meet, to fill in the genders, age groups and swims in their usual order, with relays where they usually go. Then change anything you like before clicking **Add events**.

| Meet type | Parts | What they fill in |
|---|---|---|
| Age group | 10 & under; 11 & over | 8&U and 9-10: 50s of each stroke, the 100 IM, 100 free and two relays. 11-12, 13-14 and 15&O: 50 to 500 free, 100s of each stroke, 200 and 400 IM and two relays. |
| Senior / open | Open | Every Olympic-style swim from the 50 free to the 1650 free, and three relays. |
| High school | Varsity | The usual high-school order, from the 200 medley relay to the 400 free relay. Add diving yourself. |
| College | Championship | A championship meet's swims and relays, in a common order. |
| Masters | Individual; Relays | 18 & over in every stroke and distance, placed in five-year age groups from 18-24 to 100-104 (see [Combined events](#combined-events)); women's, men's and mixed 200 free and medley relays for summed ages 72 & over, placed in the usual summed-age groups (72-99, 100-119, 120-159 and so on; see [Combined relays](#combined-relays)). |

In metre pools the 500, 1000 and 1650 free become the 400, 800 and 1500, and in a 50 m pool the 100 IM becomes the 200 IM. These programs are common starting points, not any governing body's official order of events.

The line at the bottom says how many events will be created and how they're numbered. Events the meet already has (same gender, ages, distance, stroke and round) are left out and don't use up a number. The whole set is one change, so a single <kbd>Ctrl</kbd>+<kbd>Z</kbd> removes it again.

### Importing events from Hy-Tek Meet Manager

If the meet was set up in Hy-Tek Meet Manager, bring its events across instead of typing them:

1. In Meet Manager, choose **Set-up → Timing Console Interface**, pick **Generic Network File Sharing**, and download the event setups. Meet Manager writes a file called `generic.sch` in its database folder.
2. In One Meet, set the meet's course first (see [Meet setup](#meet-setup)), then choose **File → Import Events…** and pick the `.sch` file.
3. One Meet lists the events it will add, with anything it can't add and why:

   ![The events a generic.sch file will add](images/app/event-import-dialog.png)

4. Click **Import**. It's one change, so <kbd>Ctrl</kbd>+<kbd>Z</kbd> removes them all again.

What comes across:

- Each event keeps its **number**, gender (`X` in the file is mixed), distance, stroke, and whether it's a relay.
- **Age groups:** Meet Manager usually leaves the file's age columns empty, so One Meet reads the age group from the event's name: `12-13`, `16+`, `10 & Under`, `15 & Over`. An event whose name has no age group is open.
- **Prelims and finals:** an event listed for prelims becomes a prelim and a final with the same number. Every other event is a timed final.
- **Relays** always have four swimmers in One Meet. A relay named for more, like `8x50M Free`, is added as a four-swimmer relay of the same total distance, and the list says so.

Some things aren't brought across:

- **Event numbers already in the meet** are skipped, so importing the file twice adds nothing.
- **Distances that don't fit the pool** (a 25 in a 50 m pool) are skipped.
- **The course** isn't in the file. If the event names say another course (for example `SC Meter` in a yards meet), the list warns you. Distances are added as they are either way.
- **Sessions, seeding rules and qualifying times** aren't in the file. Arrange the events into sessions afterwards.

> **Note:** Hy-Tek doesn't publish the layout of `generic.sch`. One Meet reads it the way Meet Manager wrote it in the files tried so far, so check the list before clicking **Import**.

## Sessions

A session is a block of the meet with its own warm-up and start time, such as **Saturday Morning**. Each session holds its events in the order they're swum. Add your events first, then arrange them into sessions on the **Sessions** screen.

![The Sessions screen with the sample meet's Saturday session](images/app/sessions.png)

- **Add a session:** click **Add session**. The next free number is filled in, on the same day as the last session.
- **Change a session's details:** select it and click **Edit session**.
- **Delete a session:** select it and click **Delete session**. Its events stay in the meet; they just aren't in a session any more.

![Adding a session](images/app/session-dialog.png)

| Field | Notes |
|---|---|
| Session number | Sessions are numbered in the order they're swum. Each number can be used once. |
| Day | One of the meet's days, typed in your [date style](main-window.md#typing-dates) or picked from the calendar. |
| Session name | Optional, e.g. **Saturday Morning**. The session is called **Session 1: Saturday Morning**, or just **Session 1** without a name. |
| Individual events per athlete in this session | Optional. The most individual events one athlete may swim in this session. |
| Warm-up starts, Warm-up ends, Session starts | Optional. Type 24-hour times like `07:30` or `17:45`, or `5:45 PM`. Warm-up must end after it starts, and the session can't start before warm-up ends. |

### Putting events in a session

1. Select the session and click **Add events**.
2. Tick the events to add. The list shows the events that aren't in a session yet. To move an event from another session, tick **Also show events that are in another session**.
3. Click **Add**. The events go at the end of the session, in event-number order.

![Picking events to add to a session](images/app/add-events-dialog.png)

An event is swum in one session only, so adding an event that's in another session moves it.

### Changing the order

The session lists its events in swimming order. Use the arrows on an event's row to move it earlier or later, and the cross to take it out of the session. Moving events doesn't change their numbers.

### Renumbering events

Once the events are in swimming order, click **Renumber events in swimming order…** at the bottom of the session list. Events get the numbers 1, 2, 3… in the order they're swum: through session 1, then session 2 and so on. Events that aren't in a session come last. A prelim and its final share a number, so they keep sharing one. One Meet tells you how many events will change before it does anything, and you can undo it.

The bottom of the session list shows how many events aren't in any session yet. Once a meet has sessions, the **Events** screen shows which session each event is in.

### Estimated times

Under the session's title, One Meet estimates how long the session takes and, if the session has a start time, when it ends. Each event shows when it's expected to start (`~09:13`), or how long after the start of the session (`+12 min`) when there's no start time.

The estimate is rough, for planning:

- A heat lasts as long as its slowest swimmer's seed time. A swimmer with no time counts as 1:30 per 100.
- Heats are 30 seconds apart, and events a minute apart.
- Events that aren't seeded yet use the heats they would have now. The estimate changes as entries come in.

Printed heat sheets show the same estimated start time for each event (see [What's on the pages](printing.md#whats-on-the-pages)).

> **Tip:** Every change on this screen can be undone with <kbd>Ctrl</kbd>+<kbd>Z</kbd>, including deleting a session.
