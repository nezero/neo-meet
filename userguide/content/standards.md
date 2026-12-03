# Time standards

Time standards (cuts) are the times swimmers aim for: motivational standards such as B, BB, A… AAAA, or qualifying times for a championship. Neo Meet shows which standard each swim achieves.

## The Time Standards window

On the **Meet** screen, click **Time standards** (or find "Time standards…" in the [command palette](main-window.md#command-palette)).

![The Time Standards window](images/app/standards-dialog.png)

- Standards are grouped by their name (**A**, **BB**, **Sectionals**…). **Delete all** removes a whole set, for example last season's.
- **Add standard** adds one: the standard's name, gender, age group (minimum and maximum age, empty for no limit), distance, individual or relay, stroke, course and time.
- **Import CSV…** and **Export CSV…** read and save standards files (see [Standards files](#standards-files)).

A standard counts for an event when the gender, age group, distance, stroke, individual/relay and course all match the event in the meet's course. A swim **at or under** the standard's time achieves it.

## Where standards show

- **Run screen:** as soon as a time is entered, the hardest standard it achieves shows next to the lane (for example **BB**).
- **Results:** **Achieved BB** is printed under the swim.
- **Heat sheets and psych sheets:** the hardest standard a seed time already meets follows it (`1:19.32 BB`).

## Standards files

A standards file is a CSV file with the same columns as a [records file](records.md#records-files), without holder, team and date:

```
set,gender,min_age,max_age,distance,stroke,relay,course,time
BB,F,,10,100,free,no,SCY,1:21.49
A,M,11,12,50,fly,no,SCY,32.19
```

Lines that can't be read are skipped and listed after the import.

> **Note:** Refusing entries slower than a standard uses each event's **Qualifying time** (see [Meet setup](meet-setup.md)). Achieved standards on the athlete's page are planned.
