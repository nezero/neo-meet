# What's new

## Version 1.0.0 (preview)

The first preview of One Meet.

- **Meet files.** Each meet is one `.onemeet` file that saves automatically as you work. You can open recent meets, save a copy at any time, rename or move the meet with **File → Save As…**, and double-click a meet file to open it. See [Meet files](meet-files.md).
- **Set up a whole meet.** Create an empty meet with **File → New Meet…**, then edit the meet setup and add, change and delete teams, athletes and events. Every change is saved to the meet file straight away. See [Setting up a meet](meet-setup.md).
- **Undo and redo.** Every change can be undone with <kbd>Ctrl</kbd>+<kbd>Z</kbd>, including deletions, and deleting something shows an **Undo** button straight away. Undo is saved in the meet file, so it still works after closing and reopening the meet. See [Undo and backups](undo-backups.md).
- **Automatic backups.** The open meet is backed up on this computer when it's opened, every few minutes while it changes, and when it's closed. **File → Backup Settings…** sets how often and how many, and can copy every backup to a second folder such as a USB stick. **File → Restore from Backup…** brings one back as a new file.
- **Check meet.** Finds duplicate athletes (and merges them), lane clashes, ineligible swimmers, entry-limit breaches and loose ends. See [Checking the meet](main-window.md#checking-the-meet).
- **Command palette.** <kbd>Ctrl</kbd>+<kbd>K</kbd> finds and runs any command, and jumps to any event, athlete, team or session. See [Command palette](main-window.md#command-palette).
- **Several windows.** **Window → New Window** opens the meet in another window, for example to keep events on one screen and athletes on another. Changes show up in every window straight away. See [Several windows](main-window.md#several-windows).
- **Protection against opening a meet twice.** If a meet is already open in another copy of One Meet, for example on another laptop sharing the folder, One Meet says where and asks before opening it. See [A meet open in two places](meet-files.md#a-meet-open-in-two-places).
- **Change history.** Every meet file records every change, when and on which computer it was made. **File → Change History…** shows them, and saves a copy of the meet as it was at any earlier moment. See [Change history](meet-files.md#change-history).
- **Add many events at once.** Type the age groups and swims (`8&U, 9-10` and `50 free, 100 back`) and One Meet creates every combination for girls and boys, numbered in order. See [Adding several events at once](meet-setup.md#adding-several-events-at-once).
- **Import events from Hy-Tek Meet Manager.** **File → Import Events…** reads the `generic.sch` event list Meet Manager writes for timing consoles, with age groups taken from the event names. See [Importing events from Hy-Tek Meet Manager](meet-setup.md#importing-events-from-hy-tek-meet-manager).
- **Import entries.** Read coaches' entry files from Hy-Tek Team Manager (`.hy3`, `.zip`) or SDIF (`.cl2`), with a summary of what will change first. Importing a corrected file again updates the entries. See [Importing entries](importing.md).
- **Print preview.** **Preview…** in **Print or save** shows every page before you print or save it. See [Preview before printing](printing.md#preview-before-printing).
- **Print one event.** **Print results…** on the Run screen, **Print…** on the Events screen, or **One event** in **Print or save** prints a single event's results, heat sheet, psych sheet, lane timer sheets or labels. See [Printing one event](printing.md#printing-one-event).
- **Award labels.** Print a label for each placed swimmer on standard 3 × 10 (Letter) or 3 × 7 (A4) label sheets. See [Award labels](printing.md#award-labels).
- **Entry fees and invoices.** Set fees per entry, relay, athlete and team, and print an invoice per team, and an entries-by-team list for coaches. See [Invoices](printing.md#invoices).
- **Entry deadline.** Entries made after the deadline are marked late and charged a late fee on the invoice; the referee can waive it. See [Late entries](entries.md#late-entries).
- **Team contacts.** A team can have a coach, email and phone, printed on its invoice and entry list. See [Teams](meet-setup.md#teams).
- **Event scoring.** An event can score double points, or none. See [Team scores](scores.md#how-points-are-worked-out).
- **Next year's meet.** File → New Meet from This One starts a new meet with this one's settings, events, sessions, records and standards. See [Next year's meet](meet-files.md#next-years-meet).
- **Estimated session times.** The Sessions screen estimates each session's length and end time, and when each event starts. See [Estimated times](meet-setup.md#estimated-times). Printed heat sheets show each event's estimated start, such as **Starts about 09:42**.
- **Athlete achievements.** The athlete details show the time dropped from each seed time, standards achieved and records broken. See [Athletes](main-window.md#athletes).
- **History of one athlete or entry.** **History** on an athlete or an entry lists every change made to it, when, and on which computer. See [History of one athlete or entry](meet-files.md#history-of-one-athlete-or-entry).
- **Preferences.** **File → Preferences…** chooses names as "Last, First" or "First Last", light or dark colours, and the course and lanes for new meets. See [Preferences](main-window.md#preferences).
- **Seeding rules per event.** Swim an event fastest heat first, put exhibition swims in the slowest heats, choose how many heats are circle-seeded, leave lanes empty or use every other lane, and seed each age group in heats of its own. See [Seeding rules](heat-sheets.md#seeding-rules).
- **Add or remove a swimmer from the Athletes screen.** **Add to event…** and **Remove** in an athlete's details; a seeded event that hasn't been swum has its seeding cleared, ready to seed again. See [Adding a swimmer to an event](main-window.md#adding-a-swimmer-to-an-event-or-taking-them-out).
- **Entry grid.** Enter a swimmer in all their events at once from the keyboard: type a seed time or NT next to each event, with warnings as you go. See [Entry grid](entries.md#entry-grid).
- **Meet types.** Choose Age group, Senior / open, High school, College or Masters in meet setup, and the usual team scoring and entry limits are filled in. See [Meet types](meet-setup.md#meet-types).
- **Typical event programs.** **Add several…** fills in the usual events for the meet type in one click, relays included; the swims box also takes relays mixed with individual events (`200 medley relay, 200 free`). See [Typical programs](meet-setup.md#typical-programs).
- **Combined events.** Several age groups, or girls and boys, swim one event together and are placed and scored separately, with results, labels, records and team scores per group. Masters events are placed in five-year age groups. Relays can be combined too, by the oldest swimmer's age or, in Masters, the summed age. See [Combined events](meet-setup.md#combined-events).
- **High-point awards.** The Scores screen and a new printout list the swimmers with the most individual points in each gender and age group, with ties broken by first places. Relays can count (a quarter or all of the points per swimmer), you can choose the age groups, and labels can be printed for the top swimmers. See [High-point awards](scores.md#high-point-awards).
- **Dual, tri and quad meets.** The Scores screen scores every pair of teams head to head, with each team's wins and losses, and there's college dual meet scoring (9-4-3-2-1, relays 11-4-2). See [Dual, tri and quad meets](scores.md#dual-tri-and-quad-meets).
- **Reports as web pages and spreadsheets.** Every report can be saved as a web page or a CSV file as well as a PDF. **File → Print or Save as PDF…** is now **File → Print or Save…**. See [Web pages and spreadsheets](printing.md#web-pages-and-spreadsheets).
- **Results by team and standards achieved.** Two new printouts: each team's swimmers with their times, places and points, and every swimmer who made a time standard. See [Results by team](printing.md#results-by-team) and [Standards achieved](printing.md#standards-achieved).
- **Purge.** Remove the results, the seeding or the entries of an event, a session or the whole meet in one step, for example after a practice run. See [Purging results, seeding or entries](main-window.md#purging-results-seeding-or-entries).
- **Dual meet lanes.** Give each team its own lanes and every event is seeded by team, as in high school dual meets. See [Dual meet lanes](heat-sheets.md#dual-meet-lanes).
- **Bonus heats and "slower than" cut-offs.** Finals can have a bonus heat for the next fastest swimmers, swum for a time only, and an event can have a cut-off that warns about entries that are too fast. See [Bonus heat](finals.md#bonus-heat) and [Events](meet-setup.md#events).
- **Dates your way.** Type and show dates as 12/31/2026, 31/12/2026 or 2026-12-31 (File → Preferences), or pick them from a calendar. See [Typing dates](main-window.md#typing-dates).
- **Masters meets.** Relay age groups by the swimmers' summed age, with warnings, and ages on December 31. See [Masters meets](meet-setup.md#masters-meets).
- **Spreadsheet entries.** Import individual and relay entries from a CSV file, matched to events by number. See [Spreadsheet entries](importing.md#spreadsheet-entries).
- **Masters records files.** Import US Masters national and Masters world records from the files Hy-Tek uses (`INAT.scy`, `IWRL.lcm`…). See [Masters records files](records.md#masters-records-files).
- **Time standards.** Keep cuts such as BB, A or Sectionals (or import them from a CSV file); the Run screen, results, heat sheets and psych sheets show the standard each swim or seed time achieves. See [Time standards](standards.md).
- **Official results.** When every lane has a result, **Results official, next event** locks the event's results and moves on; printed results mark the others unofficial. See [Official results](run.md#official-results).
- **Records.** Keep meet, pool and team records (or import them from a CSV file); a record-breaking time is flagged as it's entered, heat sheets and results show records, and broken records can be updated in one click. See [Records](records.md).
- **Team scores.** Choose 16-place, 8-place or dual-meet scoring; the **Scores** screen shows the standings, overall and by gender and age group, as results come in. See [Team scores](scores.md).
- **Run the meet.** The **Run** screen takes results heat by heat from the keyboard: times (`5987` = 59.87), NS, DNF, DFS, SCR and DQ with a reason (picked from common reasons for the stroke, or typed), or each lane's watch times, from which the official time is worked out. Places are worked out as you go. See [Running the meet](run.md).
- **Positive check-in.** Events can require swimmers to check in; only those who did are seeded. See [Positive check-in](entries.md#positive-check-in).
- **Scratches and moving swimmers.** Scratch a swimmer before or after seeding, move a swimmer to another lane or heat (or swap two), and place late entries in empty lanes. See [Scratches](entries.md#scratches) and [Moving swimmers by hand](heat-sheets.md#moving-swimmers-by-hand).
- **Prelims, semi-finals and finals.** Create finals (A, A/B or A/B/C), optionally with semi-finals, for a prelims event and seed each round from the one before in one click; places in the finals go by final; ties for the last place get a swim-off. See [Prelims and finals](finals.md).
- **Seeding.** Seed one event, a session or the whole meet to fix its heats and lanes; late entries wait outside the heats until you reseed. See [Seeding: fixing the heats](heat-sheets.md#seeding-fixing-the-heats).
- **Print heat sheets, psych sheets, results and lane timer sheets.** Print them on any printer or save them as PDF files, for the whole meet or one session (<kbd>Ctrl</kbd>+<kbd>P</kbd>). See [Printing and PDFs](printing.md).
- **Sessions.** Group events into sessions with a day, warm-up times and a start time, and put the events of each session in swimming order. One click renumbers the events to match. See [Sessions](meet-setup.md#sessions).
- **Entries.** Enter athletes and relay teams with seed times in any course, and mark exhibition swims. Name each relay's swimmers leg by leg, with alternates. Warnings flag age group, gender, entry limit and qualifying time problems without blocking you. Entry limits can be set for the whole meet, per day, per session, for relays and for events in all (individual and relay, as in high school). See [Entries](entries.md).
- **Events, athletes and teams.** Browse every event with its entry count, search athletes by name or team (and see each athlete's swims, results and points), and see each team's size. See [The main window](main-window.md).
- **Heat sheet preview.** Standard and circle seeding, centre-out lane assignment, at least three swimmers in the first heat, ties decided by lot, and conversion of times from other courses. See [Heat sheets and seeding](heat-sheets.md).
- **Crash reports.** If One Meet ever closes because of an error, the details are kept in a log, and the next start says so and offers to copy them for support.
- **About One Meet** (in the **Help** menu) shows the version, and **Copy details** copies what support needs to know.
- **Built-in user guide.** Press <kbd>F1</kbd>, or click **Help** in the screen bar, to open this guide at the page about the screen you're on. It works offline.
- **Windows, macOS and Linux.** Installers include everything needed to run, and on Windows no administrator rights are required.

### Coming next

- Timing console connections and backup times
