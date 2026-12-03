# Records

Neo Meet keeps the records swimmers are trying to beat (meet records, pool records, team records, or any other list) and flags a swim that breaks one as soon as its time is entered.

## The Records window

On the **Meet** screen, click **Records** (or find "Records…" in the [command palette](main-window.md#command-palette)).

![The Records window with one record broken](images/app/records-dialog.png)

- Records are grouped by their **set**: Meet, Pool, Team, or whatever you call a list.
- **Add record** adds one: the set, gender, age group (minimum and maximum age, empty for no limit), distance, individual or relay, stroke, course, time, and optionally who holds it, their team and the date.
- **Edit** and **Delete** change or remove a record.
- **Import CSV…** reads records from a spreadsheet file, and **Export CSV…** saves them (see [Records files](#records-files)).

A record counts for an event when the gender, age group, distance, stroke, individual/relay and course all match the event in the meet's course.

## Breaking a record

- On the **Run** screen, a time faster than a record shows **New Meet record!** (or the set's name) next to the lane straight away. Equalling a record doesn't break it, and exhibition swims and DQs never do.
- Heat sheets print each event's records under the event name, so the announcer and swimmers know what to aim for.
- Results print **New Meet record (was 1:18.40)** under the swim.

The **Records** window lists every record broken in the meet with the fastest swim that broke it. When the results are official, click **Update records to the new times**: each broken record takes the new time, the swimmer's name, their team and the date of the session it was swum in. It's one change, so <kbd>Ctrl</kbd>+<kbd>Z</kbd> undoes it. Then use **Export CSV…** to keep the updated records for next year's meet.

## Records files

A records file is a CSV file (a spreadsheet saved as "CSV"). The first line names the columns:

```
set,gender,min_age,max_age,distance,stroke,relay,course,time,holder,team,date
Meet,F,,10,100,free,no,SCY,1:18.40,Emma Hughes,AQ,2023-12-09
Pool,X,,,200,IM,yes,LCM,1:55.00,Riptide 'A',RT,
```

| Column | Values |
|---|---|
| set | Any name: Meet, Pool, Team… |
| gender | `F`, `M` or `X` (mixed) |
| min_age, max_age | Ages, or empty for no limit |
| distance | e.g. `100` |
| stroke | `free`, `back`, `breast`, `fly` or `IM` |
| relay | `yes` or `no` |
| course | `SCY`, `SCM` or `LCM` |
| time | e.g. `1:02.34` or `26.80` |
| holder, team, date | Optional; the date as `YYYY-MM-DD` |

Lines that can't be read are skipped and listed after the import. Importing adds the file's records to the meet's; it doesn't replace them.

> **Note:** Hy-Tek `.rec` record files are planned. For cut times such as AAAA, see [Time standards](standards.md).
