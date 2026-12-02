# Running the meet

On meet day, the **Run** screen is where results go in: pick an event and heat, type each lane's time and press <kbd>Enter</kbd>. Places update as you go.

![The Run screen part-way through heat 2 of event 1](images/app/run.png)

## Before you start

Seed the events first, so their heats and lanes are fixed (see [Seeding: fixing the heats](heat-sheets.md#seeding-fixing-the-heats)). An event that isn't seeded shows a **Seed event** button on the Run screen instead of lanes.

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

After a `DQ`, <kbd>Enter</kbd> goes to the **DQ reason** box next to it. Type the reason (for example, "One-hand touch") and press <kbd>Enter</kbd> again to go on.

Clicking away from a box also saves what you typed.

## Places

Places are worked out across all heats of the event and shown next to each lane and in the **Results** list below:

- Faster times place higher; equal times share a place, and the next place is skipped (1, 2, 2, 4).
- Exhibition swims are listed but don't take a place.
- DQ, NS, DNF, DFS and SCR results take no place and are listed last.

## Mistakes

Every result is a change like any other, so <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes the last one. A DQ with a reason is two changes: the DQ, then its reason. You can also click a box, correct it and press <kbd>Enter</kbd>.

Once an event has results, its heats can't be reseeded.

To print results, choose **File → Print or Save as PDF…** and **Results** (see [Printing and PDFs](printing.md#results)).

> **Note:** Timing consoles, touchpad and backup times, splits and team scores are planned.
