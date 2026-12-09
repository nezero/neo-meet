# Running the meet

On meet day, the **Run** screen is where results go in: pick an event and heat, type each lane's time and press <kbd>Enter</kbd>. Places update as you go.

![The Run screen part-way through heat 2 of event 1](images/app/run.png)

## Before you start

Seed the events first, so their heats and lanes are fixed (see [Seeding: fixing the heats](heat-sheets.md#seeding-fixing-the-heats)). An event that isn't seeded shows a **Seed event** button on the Run screen instead of lanes.

To let spectators follow the heats and results on their phones, choose **File → Go Live…** (see [Live results](live-results.md)).

## Entering results

1. Click **Run** in the bar on the left. The list shows every event in swimming order with its progress: **Not seeded**, **Ready**, **3 of 9 swum** or **Done**. The first event that isn't finished is selected.
2. Choose the heat with the **Heat 1**, **Heat 2**… buttons. A tick marks heats with every result in.
3. Click the first lane's box, type the time and press <kbd>Enter</kbd>. The result is saved and the next lane's box is selected. After the last lane, <kbd>Enter</kbd> moves on to the next heat, and after the last heat to the next event.

| Type | Means |
|---|---|
| `5987` or `59.87` | 59.87 seconds. Digits only work like seed times: `10234` is 1:02.34. |
| `1:02.34` | 1 minute 2.34 seconds |
| `NS` | No show |
| `DNF` | Did not finish |
| `DFS` | Declared false start |
| `SCR` | Scratched |
| `DQ` | Disqualified. Add the time if it was taken: `DQ 1:02.34`. |
| (empty) | No result; clearing a box removes a saved result |

Capital letters don't matter. If what you typed isn't a time or a code, the box turns red and nothing is saved.

After a `DQ`, <kbd>Enter</kbd> goes to the **DQ reason** box next to it. Then:

- **Pick from the list:** click the arrow in the box. Each infraction shows the World Aquatics rule it breaks, such as **SW 7.7**, then what happened. They're grouped as on the officials' card: the start, the event's stroke (every stroke and the medley rules for a medley event), then the race (relay rules for relays only). Click one, then press <kbd>Enter</kbd>.
- **Type the rule number:** type `7.7` (or `SW 7.7`) and press <kbd>Enter</kbd>. If only one infraction in the event's list has that rule, it's filled in with its words: `SW 7.7 Did not touch at the turn or finish with both hands; separated; simultaneously`. Some rules cover several infractions (rule 7.4 has three), so pick those from the list.
- **Type your own reason:** anything else is kept as you type it, for example "Late to the blocks".

![The DQ reasons for a freestyle event, with their rule numbers](images/app/dq-reasons.png)

You can edit a picked reason before saving. Printed results show the reason under the swim, rule number included.

The list is the World Aquatics *Swimming Rule Quick Reference Infraction Sheet* (13 March 2026), word for word. Like that card, it doesn't cover every rule, and it follows World Aquatics rules: under USA Swimming, NFHS or NCAA rules, type the reason instead. Other rule books' code lists are planned.

> **Note:** The list holds plain descriptions, not a governing body's numbered DQ codes.

Clicking away from a box also saves what you typed.

## Watch times

Without touchpads, lane timers time each swim on stopwatches, usually three per lane (the [lane timer sheets](printing.md#lane-timer-sheets) have room for them). Click **Watch times** above the lanes to type them in:

1. Each lane gets three boxes, **Watch 1** to **Watch 3**, before the time box.
2. Type each watch's time and press <kbd>Enter</kbd> to go to the next box. After the third (empty boxes are fine), <kbd>Enter</kbd> saves the lane and goes on to the next one.
3. The official time is worked out for you and shown greyed in the time box:
   - three watches: the **middle** time (which is also the time two watches agree on, when two agree);
   - two watches: the **average**, with the thousandths dropped (1:02.34 and 1:02.37 give 1:02.35);
   - one watch: that time.

To use a different official time, type it in the time box; the watch times are kept with it. Codes such as `DQ` work as usual. The whole lane is one change, so <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes it in one go.

## Places

Places are worked out across all heats of the event and shown next to each lane and in the **Results** list below:

- Faster times place higher; equal times share a place, and the next place is skipped (1, 2, 2, 4).
- Exhibition swims are listed but don't take a place.
- DQ, NS, DNF, DFS and SCR results take no place and are listed last.
- In a [combined event](meet-setup.md#combined-events), places are within each group, and the **Results** list has a heading per group.

## Official results

When every lane of the event has a time or a code (NS, DQ…), and the referee has checked them, click **Results official, next event**. The event's results are locked, the event list shows it as **Official**, and the Run screen moves on to the next event. Printed results show **Unofficial results** under every event that isn't official yet.

Official results can't be typed over, scratched, moved, reseeded or removed. To correct one, open the event and click **Take back** next to **✓ Results official**, correct it, then make the results official again. Both steps can be undone with <kbd>Ctrl</kbd>+<kbd>Z</kbd>.

To print or post this event's results, click **Print results…** under the event (see [Printing one event](printing.md#printing-one-event)).

## Mistakes

Every result is a change like any other, so <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes the last one. A DQ with a reason is two changes: the DQ, then its reason. You can also click a box, correct it and press <kbd>Enter</kbd>.

Once an event has results, its heats can't be reseeded.

To print results, choose **File → Print or Save…** and **Results** (see [Printing and PDFs](printing.md#results)).

> **Note:** Timing consoles, touchpad and backup times, splits and team scores are planned.
