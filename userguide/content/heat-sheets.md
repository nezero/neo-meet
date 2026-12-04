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

## Seeding: fixing the heats

Until an event is seeded, its heat sheet is a **preview**: it's worked out again whenever you look, so it always reflects the latest entries. Once entries close, seed the event to fix its heats and lanes. From then on they stay exactly as they are, even if entries change, so the heat sheet you printed stays right.

- **Seed one event:** on the **Heat sheet** tab, choose **Standard seeding** or **Circle seed top 3**, then click **Seed event**.
- **Seed many events:** click **Seed events…** under the event list. Choose the whole meet or one session and the seeding method. Events already seeded stay as they are unless you tick **Also reseed events that are already seeded**. The line at the bottom says how many will be seeded.
- **Reseed** an event to seed it afresh with the latest entries, or **Clear seeding** to go back to the preview.

After seeding:

- An entry added later isn't in any heat. It's listed above the heats as **Not in a heat yet**. Place it in an empty lane (see [Moving swimmers by hand](#moving-swimmers-by-hand)), reseed the event, or leave it out.
- Removing an entry leaves its lane empty; the other swimmers stay where they are.
- Changing an entry's seed time doesn't move it.
- Once an event has results, its heats can't be reseeded or cleared.
- For an event with positive check-in, only swimmers who checked in are seeded (see [Positive check-in](entries.md#positive-check-in)).

Seeding many events at once is one change, so a single <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes it.

## Moving swimmers by hand

Once an event is seeded, each row on the **Heat sheet** tab has a **Move…** button.

1. Click **Move…** on the swimmer's row.
2. Choose the heat, or **New heat** to add one after the last.
3. Click a lane. Each lane shows who's in it. Choosing an occupied lane **swaps** the two swimmers; choosing an empty one just moves the swimmer.
4. Click **Move**.

Swimmers entered after seeding are listed above the heats with **Place in a lane…**: put them in an empty lane without reseeding everyone else. Swims that already have a result can't move.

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

## Seeding rules

Each timed-final or prelim event has its own seeding rules in its event window (see [Events](meet-setup.md#events)):

- **Heat order:** normally heat 1 is the slowest heat and the last heat the fastest. With **Fastest heat first**, the same heats are swum the other way round: heat 1 is the fastest. The slowest heat, now swum last, still has at least three swimmers.
- **Exhibition swims:** normally seeded by their time like everyone else. With **In the slowest heats**, they're seeded after every scoring swimmer, so they fill the slowest heats.
- **Circle seeding:** **As chosen when seeding** follows the **Circle seed top 3** switch. **Never** always seeds the event the standard way, and **Fastest 2 heats** (or 1, 3, 4) always circle-seeds that many heats, whatever the switch says.
- **Seed by age group** (individual events): type age groups such as `13-14, 15&O`, and each group is seeded into heats of its own, swum in the order typed. Swimmers in none of the groups are seeded last. Useful when an open event is scored by age group.

Two lane rules apply to every round, finals too:

- **Lanes not used:** lanes this event leaves empty, such as `1, 8`, on top of the lanes the pool never uses.
- **Every other lane:** only the centre lane and every second lane from it are used, for example 2, 4, 6 and 8 in an 8-lane pool. Useful for distance events or to leave room between swimmers.

If the rules would leave no lane at all, they're ignored. Finals, semi-finals and swim-offs are otherwise seeded their own way (see [Prelims and finals](finals.md)), and fill the lanes the event uses.

## Dual meet lanes

In a high school dual meet, each team usually swims in its own lanes, whatever the times: the home team in lanes 2, 4 and 6, say, and the visitors in 1, 3 and 5. Give each team its **Dual meet lanes** in the team window (see [Teams](meet-setup.md#teams)). Once any team has lanes, every timed-final and prelim event is seeded by team:

- Each team's swimmers go in that team's lanes: its fastest in its most central lane, the next in its next most central lane, and so on.
- A team with more swimmers than lanes swims the rest in another heat, with its slower swimmers in the slower heat. Heats only hold swimmers of teams with lanes left, so a slower heat can be small.
- Swimmers of teams without lanes take the lanes no team has, then any lane left empty.
- **Fastest heat first**, **In the slowest heats** (exhibitions) and the lanes the event doesn't use still apply. Circle seeding and seeding by age group don't.

Finals, semi-finals and swim-offs are still seeded by time.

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
