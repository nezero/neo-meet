# Heat sheets and seeding

Seeding puts swimmers into heats and lanes based on their entry (seed) times. Neo Meet follows the standard rules used in competitive swimming. To see it, go to the **Events** screen, select an event and click the **Heat sheet** tab. To print the whole meet's heat sheet or save it as a PDF, see [Printing and PDFs](printing.md).

## Reading a heat sheet

Heats are listed in the order they will be swum. Heat 1 is swum first and has the slowest swimmers. Each row shows:

| Column | Meaning |
|---|---|
| Lane | Lane number |
| Name | The swimmer (last name, first name) |
| Team | Team code |
| Seed | Entry time. `NT` means no time. A letter after the time shows the time was swum in a different course: `L` long course meters, `S` short course meters, `Y` short course yards. |

![A heat sheet](images/app/events-heat-sheet.png)

> **Note:** The heat sheet is a preview. It's worked out again every time you look at it, so it always reflects the latest entries, and it isn't saved yet. Locking heats and moving swimmers by hand are planned.

## Standard seeding

Standard seeding is the default.

1. Swimmers are sorted from fastest to slowest seed time.
2. The **fastest swimmers go in the last heat**, the next fastest in the heat before, and so on. The slowest swimmers end up in the first heat.
3. The first heat always has **at least three swimmers** when possible. If it would have fewer, the slowest swimmers from the second heat move into it.

## Circle seeding

Choose **Circle seed top 3** to circle-seed the three fastest heats. This is common in prelims at championship meets, so that the fastest swimmers are spread across several heats.

- The fastest swimmer goes in the last heat, the 2nd fastest in the second-to-last heat, the 3rd fastest in the third-to-last heat.
- The 4th fastest goes back to the last heat, the 5th to the second-to-last heat, and so on.
- Any slower heats are seeded the standard way.

If there are fewer than three heats, every heat is circle-seeded.

## Lane assignment

Within each heat, the fastest swimmer gets the **centre lane** and the others spread outwards, alternating sides:

| Pool | Lanes from fastest to slowest |
|---|---|
| 6 lanes | 3, 4, 2, 5, 1, 6 |
| 8 lanes | 4, 5, 3, 6, 2, 7, 1, 8 |
| 10 lanes | 5, 6, 4, 7, 3, 8, 2, 9, 1, 10 |

If some lanes aren't used for racing (for example the outside lanes of a 10-lane pool), Neo Meet seeds as if the pool only had the lanes in use.

## Swimmers without a time

Swimmers with no seed time (`NT`) are seeded after everyone who has a time, so they end up in the slowest heats.

## Tied seed times

When swimmers have exactly the same seed time, their order is **decided by lot** (randomly), as the rules require. For a given event the draw is the same every time you view it, so the heat sheet doesn't change unexpectedly.

## Times from other courses

A swimmer may enter with a time from a different course, for example a long course time in a short course yards meet. For seeding, Neo Meet converts that time to the meet's course so that everyone is compared fairly. The heat sheet still shows the **original** time with its course letter.

> **Note:** The conversion uses standard approximate factors. They're fine for seeding but aren't an official conversion table. Official conversion tables are planned.
