# Prelims and finals

Most events are **timed finals**: everyone swims once, and the times decide the places. In a **prelims and finals** event, everyone swims the prelims, and the fastest swim again in the finals, which decide the places.

## Set up prelims and finals

1. Add the event (or edit it) with **Round** set to **Preliminaries** (see [Events](meet-setup.md#events)).
2. Select it on the **Events** screen and click **Create finals…**.
3. Choose the finals:
   - **A final**: one final heat, as many swimmers as the pool has lanes.
   - **A and B finals**: two final heats (8 lanes: 16 swimmers).
   - **A, B and C finals**: three final heats.
4. To have semi-finals between the prelims and the finals, tick **With semi-finals**.
5. Click **Create**. A new event with the same number appears, with round **Finals** (and one with round **Semi-Finals**, if you ticked it). Put them in sessions like any other event (see [Sessions](meet-setup.md#sessions)).

You can also add a finals event yourself with **Round** set to **Finals**; choose its **Finals** in the event window.

## Seed the finals

When every prelims swim has a result (a time, or NS, DQ and so on), select the prelims event and click **Seed finals**. Neo Meet:

- takes the fastest swimmers by place in the prelims, as many as the finals hold;
- enters them in the finals with their prelims time as the seed time;
- seeds the finals so the **A final** (the fastest swimmers) is the **last** heat, the B final the one before, and so on. The A final is never borrowed from to fill another heat.

Until the finals have results you can **Reseed finals**, for example after correcting a prelims time.

### Bonus heat

A bonus heat gives the next fastest swimmers after the finalists one more swim, for a time only. To have one, edit the finals event (select it on the **Events** screen and click **Edit**) and choose **Bonus heat for the next fastest**. Then **Seed finals** also:

- takes the swimmers placed right after the finalists in the prelims (or semi-finals), as many as the pool has lanes;
- seeds them in **heat 1**, called **Bonus heat**, before the finals.

Bonus heat swims are exhibition swims: they get a time but no place and no team points, and they're listed after the finalists in the results. If nobody is left after the finalists, there's no bonus heat.

### Semi-finals

With semi-finals, there are two steps instead of one:

1. When every prelims swim has a result, click **Seed semi-finals**. The fastest swimmers from the prelims, two heats' worth (16 with 8 lanes), are **circle-seeded** into two semi-finals, so the fastest swimmers are spread over both. On screen and in printouts they're called **Semi-final 1** and **Semi-final 2**.
2. When every semi-final swim has a result, click **Seed finals**. The fastest swimmers **by time across both semi-finals** make the finals.

### Swim-offs

If swimmers tie for the last place in the finals (in the prelims, or in the semi-finals when there are some), **Seed finals** says who, and a **Create swim-off** button appears:

1. Click **Create swim-off**. A swim-off event with the same number appears (round **Swim-off**), with just the tied swimmers, already seeded.
2. Put it in a session if you like, and enter its results on the **Run** screen like any other event.
3. Click **Seed finals** again. The swim-off's order decides who takes the last places.

If the swim-off is tied as well, Neo Meet says so: hold another, or move swimmers by hand. Swim-offs don't count towards team scores.

## Places in the finals

In finals with several heats, places go **by final**, whatever the times: the A final takes places 1–8, the B final 9–16 and the C final 17–24 (with 8 lanes). A B-final swimmer who swims faster than the A-final winner still places 9th. On the **Run** screen and in printouts the heats are called **A final**, **B final** and **C final**.

For team scores, the finals count and the prelims and semi-finals don't (see [Team scores](scores.md)).

