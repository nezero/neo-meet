# Team scores

Neo Meet adds up team points as results come in. The **Scores** screen shows the standings at any moment, and the [high-point swimmers](#high-point-awards) of each age group.

![Team scores after six events](images/app/scores.png)

## Choosing the scoring

Choose the scoring in meet setup (**Meet → Edit meet → Team scoring**):

| Scoring | Points |
|---|---|
| **16 places** | 20, 17, 16, 15, 14, 13, 12, 11, 9, 7, 6, 5, 4, 3, 2, 1 for places 1–16; relays score double. At most 4 swimmers per team score in an individual event, and 1 relay per team in a relay event. |
| **8 places** | 9, 7, 6, 5, 4, 3, 2, 1; relays score double (18, 14, 12…). |
| **Dual meet** | 6, 4, 3, 2, 1; relays 8, 4, 2. At most 3 swimmers and 2 relays per team score in an event. |
| **College dual meet** | 9, 4, 3, 2, 1; relays 11, 4, 2. At most 3 swimmers and 2 relays per team score in an event. |
| **No team scoring** | No points; the Scores screen says so. |

You can change the scoring at any time; the standings are worked out again straight away.

## How points are worked out

- Points go by place in each event, across all its heats (see [Places](run.md#places)). In a [combined event](meet-setup.md#combined-events), each group's places score separately.
- Swimmers with equal times share the points of the places they take: two swimmers tied for 3rd in 16-place scoring each get (16 + 15) ÷ 2 = 15.5.
- Exhibition swims, DQs and other results without a place score nothing and don't take a scoring place.
- A swimmer beyond their team's limit for the event scores nothing, and the next swimmer from another team moves up into the scoring places.
- An event can score **Double points** (for example a final relay) or **Doesn't score** (for example a fun event); set **Team points** in the event's window (see [Events](meet-setup.md#events)). Places are unchanged; only the points are doubled or left out.

## The Scores screen

- The line at the top says which scoring the meet uses and how many events have results.
- **All events** shows the meet total. **Girls**, **Boys** (or **Women**, **Men**, **Mixed**) and each age group show the standings for just those events.
- Teams with equal points share a place. **Scoring swims** counts each team's swims that earned points.

To print the standings, choose **File → Print or Save as PDF…** and **Team Scores**. The printout has the overall standings, then each gender and age group. With three or more teams, each part also lists the [head-to-head](#dual-tri-and-quad-meets) scores and records.

## Dual, tri and quad meets

When three or four teams meet, each pair of teams is often scored as a dual meet of its own. Choose **Head to head** at the top of the **Scores** screen.

![Head-to-head scores in a four-team meet](images/app/head-to-head.png)

- Every pair of teams with entries gets a score, like **AQ 189 – 173 BS**. The winner is in bold.
- For each pair, only the two teams' swims count. They're placed again among themselves: if the 1st, 2nd and 3rd places in an event are AQ, RT and BS, then in **AQ – BS** the BS swimmer is 2nd. Then the meet's scoring is applied as usual, with its limits per team and **Double points** events.
- With three or more teams, **Records** lists each team's wins, losses and ties, best first.
- The **Events** choices work here too, for example to score the women's and men's meets separately.

This works with any scoring, but it's meant for **Dual meet** or **College dual meet** scoring.

## High-point awards

Choose **High-point swimmers** at the top of the **Scores** screen to see who has scored the most points in each gender and age group, such as **Girls 9-10**.

![High-point swimmers after six events](images/app/high-point.png)

- A swimmer's points are the points their individual swims earned for their team under the meet's scoring, including **Double points** events. Relays count only if **High-point relays** in [meet setup](meet-setup.md#meet-setup) says so: **Each relay swimmer gets a quarter of the points**, or **Each relay swimmer gets all the points**. A relay counts once all four swimmers are named.
- The age groups are those of the meet's individual events (and the groups of [combined events](meet-setup.md#combined-events)), unless you type your own under **High-point age groups** in meet setup, like `8&U, 9-10, 11-12`. Then there's a girls' and a boys' award for each of them. Each swimmer is in the narrowest one that fits their age on the age-up date: a 10-year-old is in **9-10** rather than **10 & Under** or **Open** when the meet has both. All their individual points count there, whichever events they swam.
- **Places** lists each swimmer's scoring places, like **1st ×2, 3rd**.
- Ties go to the swimmer with more first places in individual events, then more second places, and so on. Swimmers who are still equal share the place.
- Only swimmers with points are listed.

To print them, choose **File → Print or Save as PDF…** and **High-Point Awards**. For their awards, **High-Point Labels** prints a label for the winner, the top 3 or 5, or everyone who scored, in each gender and age group (see [Award labels](printing.md#award-labels)).

