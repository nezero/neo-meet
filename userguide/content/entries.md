# Entries

An entry puts a swimmer, or a relay team, in an event with a seed time. To bring in a team's entries from a Hy-Tek or SDIF file, see [Importing entries](importing.md). Seed times decide the heats and lanes (see [Heat sheets and seeding](heat-sheets.md)).

## See an event's entries

1. Go to the **Events** screen and select an event.
2. The **Entries** tab lists everyone entered, sorted by name, with their team and seed time. The number on the tab is how many entries there are.

![The entries of an event](images/app/events-entries.png)

## Add an entry

1. Select the event and click **Add entry**.
2. Choose who swims:
   - **Individual events:** type part of the athlete's name, then click them in the list. The list shows each athlete's team, gender and age.
   - **Relays:** choose the team. The **Relay letter** fills in with the team's next free letter (A, then B, and so on).
3. Type the **Seed time**, or leave it empty for no time (`NT`).
4. If the seed time was swum in a different course from the meet, choose that course under **Seed time course**.
5. Click **Save**, or press <kbd>Enter</kbd>.

![Adding an entry. The warning explains why the athlete may not belong in this event.](images/app/entry-dialog.png)

### Who appears in the athlete list

To keep the list short, it only shows athletes who:

- aren't already entered in this event, and
- fit the event's gender and age group.

To enter someone outside the age group or gender, for example with the referee's permission, tick **Show all athletes**.

### Typing seed times

| You type | Seed time |
|---|---|
| `59.87` | 59.87 seconds |
| `1:02.34` | 1 minute 2.34 seconds |
| `10234` | 1:02.34. With three or more digits and no punctuation, the last two digits are hundredths, the two before are seconds and the rest are minutes. |
| `59` | 59.00 seconds |
| empty or `NT` | No time |

### Seed times from another course

A seed time swum in another course, for example a long course time entered in a yards meet, is converted to the meet's course for seeding. On the entries list and heat sheet the original time is shown with a letter after it: `L` long course meters, `S` short course meters, `Y` short course yards.

### Exhibition swims

Tick **Exhibition** for a swimmer who swims the event but isn't placed or scored, for example a guest swimmer.

## Entry grid

To enter many swimmers quickly from the keyboard, for example from a coach's paper entry sheet, open the **Athletes** screen and click **Entry grid** (or **Entries…** in an athlete's details, or type `entry grid` in the [command palette](main-window.md#command-palette)).

![The entry grid](images/app/entry-grid.png)

1. Pick a swimmer on the left. Type in **Search name or team** to find one.
2. On the right are the individual events they fit (gender and age), in swimming order. Choose **Every event** to see all of them.
3. Type a seed time next to each event they swim, or `NT` for no time. Clear a time to take the swimmer out of that event. <kbd>Enter</kbd> moves to the next event.
4. On the last event, <kbd>Enter</kbd> saves and moves to the next swimmer. **Save and next swimmer** does the same; choosing another swimmer saves the one shown first.

As you type, each event shows the same [warnings](#warnings) as the entry window: age or gender outside the event, entry limits (counting the events entered in the grid), and qualifying times. Times that aren't times are marked in red, and nothing is saved until they're fixed.

Each swimmer's changes are one action, so <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes them together. Entering a swimmer in an event that's already seeded, or taking them out, clears that event's seeding so it can be seeded again (not once it has been swum). A swim that already has a result can't be removed from the grid. Entries made after the [entry deadline](#late-entries) are marked late. Relays are entered in the event's **Entries** tab.

## Warnings

While you fill in an entry, One Meet checks it and shows a warning when:

- the athlete is outside the event's age group, or doesn't match its gender,
- the athlete already has the meet's maximum number of individual events, for the whole meet, for that day, or for that session (see [Meet setup](meet-setup.md#meet-setup) and [Sessions](meet-setup.md#sessions)),
- a relay swimmer already swims the meet's maximum number of relays,
- the swimmer already swims the meet's maximum number of events in all, individual events and relays together,
- the event has a qualifying time and the seed time is slower, or there's no seed time,
- the event has a **Slower than** cut-off and the seed time is at or under it (the swimmer is too fast for the event). An entry without a time is fine.

Warnings don't stop you saving. The meet referee may allow exceptions, so the decision is yours.

Some things are never allowed, and the entry isn't saved:

- entering the same athlete twice in one event,
- entering the same relay team and letter twice in one event,
- entering an athlete in a relay event, or a relay team in an individual event,
- naming a relay swimmer from another team, or one who is already on another relay in the same event.

## Change or remove an entry

- **Change an entry:** click it, or the pencil button on its row. You can change the swimmer, seed time, course and exhibition setting.
- **Remove an entry:** click the bin button on its row and confirm. Any result for that swim is deleted too.

## Late entries

If the meet has an **Entry deadline** (see [Meet setup](meet-setup.md#meet-setup)), an entry added after that day, in the entry window or by [importing](importing.md), is marked **late**. The **Entries** list shows `(late)` after the swimmer, and the team's invoice adds the late fee for each late entry.

To waive it, edit the entry and untick **Late entry**. Editing an entry that was on time never makes it late.

## Positive check-in

For events with **Check-in** set to **Swimmers must check in to be seeded** (in the event window), swimmers report to the check-in desk before a deadline, and only those who did are seeded. This avoids empty lanes from swimmers who don't turn up.

- The **Entries** tab shows a check box on each row and **Checked in: 12 of 15** at the top. Tick each swimmer as they check in, or click **Check in all**.
- Seeding leaves out anyone not checked in. The **Heat sheet** tab lists them, so you can check them in before seeding (or reseed afterwards).
- Editing an entry doesn't change its check-in. Scratched swimmers don't need to check in.

## Scratches

When a swimmer withdraws from an event, click **Scratch** on their row instead of removing the entry. The entry stays, marked **(scratched)**, and:

- before seeding, they're left out of the heats and off the psych sheet;
- after seeding (a deck scratch), their lane stays where it is and shows as scratched, so the other swimmers don't move.

Click **Unscratch** if they swim after all. A swimmer who has already swum can't be scratched. On the **Run** screen, typing `SCR` in a lane does the same as **Scratch** (see [Running the meet](run.md)).

## Relay swimmers

A relay entry can name who swims each leg, in order, and up to four alternates. You can leave the swimmers out until the coach declares them, or name only some of them.

![Choosing the swimmers of a medley relay](images/app/relay-dialog.png)

1. Add or edit the relay entry and choose the team.
2. Under **Add a swimmer**, type a name and click the swimmer. They get the next free leg; once all four legs are filled, they become an alternate. The list shows the team's athletes who aren't already on another relay in this event.
3. Arrange them:
   - The arrows move a swimmer to an earlier or later leg.
   - **To alternates** moves a leg swimmer to the alternates; **Swim a leg** moves an alternate onto a free leg.
   - The cross takes a swimmer off the relay.
4. Click **Save**.

Medley relays name the legs by stroke, in the order they're swum: backstroke, breaststroke, butterfly, freestyle. A swimmer outside the event's age group or gender gets a warning, as for individual entries, but can still be named. A mixed relay gets a warning unless its four legs are two women and two men. In a [Masters meet](meet-setup.md#masters-meets), the relay's age group is checked against the four swimmers' ages added up instead.

Choosing a different team clears the swimmers, because they must all swim for the relay's team. The **Entries** list shows each relay's swimmers under its name, and heat sheets and psych sheets print them under the relay.

> **Tip:** To change the leg order after check-in, edit the entry, move the swimmers and save. It's undoable like any other change.
