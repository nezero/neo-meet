# Printing and PDFs

One Meet prints heat sheets, psych sheets, results, lane timer sheets, team scores, entry lists, invoices and award labels straight to any printer, or saves them as PDF files to email, post online or print later.

## Print or save a report

1. Choose **File → Print or Save…** (<kbd>Ctrl</kbd>+<kbd>P</kbd>).
2. Choose the report:
   - **Heat Sheet**: the heats and lanes of every event, in swimming order.
   - **Psych Sheet**: every event's entries ranked by seed time, fastest first, before seeding.
   - **Results**: places and times of every event that has results.
   - **Lane Timer Sheets**: a page for each lane, for its timers.
   - **Results by Team**: each team's swimmers with their times, places and points.
   - **Standards Achieved**: by team, every swimmer who made a time standard.
   - **Team Scores**: the team standings (see [Team scores](scores.md)).
   - **High-Point Awards**: the high-point swimmers of each gender and age group (see [High-point awards](scores.md#high-point-awards)).
   - **Entries by Team**: each team's swimmers and their events, for coaches to check.
   - **Invoices**: what each team owes in entry fees.
   - **Award Labels**: a sticky label for each placed swimmer.
   - **High-Point Labels**: a sticky label for each of the top high-point swimmers.
3. For heat sheets, psych sheets, results, lane timer sheets and award labels, choose which **Events**: **Whole meet**, one [session](meet-setup.md#sessions), or **One event**. For one event, type its **Event number**; the event's name appears underneath. A prelim and its final share a number, so both are printed.
4. For a heat sheet, choose the **Seeding**: **Standard**, or **Circle seed fastest 3 heats** (see [Heat sheets and seeding](heat-sheets.md)).
5. Under **Save as**, choose **PDF**, **Web page** or **Spreadsheet (CSV)** if you want to save the report (see [Web pages and spreadsheets](#web-pages-and-spreadsheets)).
6. Click **Print…** to choose a printer in your computer's print window, or **Save as PDF…** (or **Save as web page…**, **Save as spreadsheet…**) to choose where to save the file. A saved file opens straight away so you can check it.

### Preview before printing

Click **Preview…** in **Print or save** to see the pages exactly as they'll print, before using any paper:

![Previewing the heat sheet of session 1](images/app/print-preview.png)

- Scroll through the pages. The top says which page you're on, such as **Page 3 of 12**.
- Click **Print…** or **Save as PDF…** to go ahead, or **Back** (or <kbd>Esc</kbd>) to return to **Print or save** with the same choices, for example to pick another session.
- The preview is drawn from the same PDF that's printed, so the paper matches it page for page.
- If you chose to save a web page or a spreadsheet, the preview still shows the printed pages. The file has the same headings and tables, without page breaks.

![The Print or save window](images/app/print-dialog.png)

Printing and saving as PDF use the same layout, so the paper copy matches the PDF.

### Printing one event

To post or hand out the results of a single event straight after it's swum:

- On the **Run** screen, click **Print results…** under the event. It's available once the event has results.
- On the **Events** screen, select the event and click **Print…** under the event list. It opens on that event's results, or its heat sheet if it hasn't been swum yet.

Both open **Print or save** with the event already chosen, so you can still change the report or save it instead.

## Web pages and spreadsheets

Any report can also be saved as:

- **Web page** (`.html`): one file with everything in it, to post on a team website or email to coaches. It opens in any browser, fits a phone screen, and follows the reader's light or dark setting. Headings, notes and tables are as in the PDF, without page breaks.
- **Spreadsheet (CSV)** (`.csv`): the report's tables, a line per row, to open in Excel, Numbers or Google Sheets. The first columns say where each row comes from: the **Section** (such as a session or team), the **Event** and the **Group** (such as a heat or a swimmer). A heading line comes first, and again wherever the columns change. Notes are left out, and the line printed under a row (a relay's swimmers, a DQ reason) goes in a last **Details** column. Labels are one line per label.

## What's on the pages

![The first page of the sample meet's heat sheet](images/app/heat-sheet-page.png)

- Every page shows the meet name, its dates, the report name, the session, and **Page 1 of 12** at the bottom.
- Each session starts on a new page, with its day, warm-up and start times.
- On heat sheets, each event shows when it should start, such as **Starts about 09:42**, worked out like the [estimated times](meet-setup.md#estimated-times) on the **Sessions** screen. It's only shown for sessions with a start time, and it's an estimate: the meet may run ahead or behind. Reseed or print again after late changes to update it.
- Events appear in swimming order: each session's events in the order set on the **Sessions** screen. Events that aren't in a session come last. A meet without sessions is printed in event-number order.
- A heat is never split across two pages. If it doesn't fit, it moves to the next page, under the event name marked **(continued)**. A long psych-sheet list carries on over the page with its column titles repeated.
- Seed times from another course show its letter, e.g. `1:44.69 L` for long course meters. They're converted for seeding and ranking. Exhibition swims are marked with an `x` before the time.
- Seeded events print their fixed heats. Events that aren't seeded yet print the preview, marked **Not seeded yet**, so seed them first (see [Seeding: fixing the heats](heat-sheets.md#seeding-fixing-the-heats)). Entries added after seeding are listed as **Not in a heat**.
- Scratched swimmers are left off psych sheets. On a seeded heat sheet a deck scratch keeps its lane, marked `SCR`.
- On a psych sheet, swimmers with equal times share a place, and swimmers with no time (NT) are listed last without a place.
- Paper is US Letter in the US, Canada and Mexico, and A4 elsewhere, based on your computer's region.

## Results

![A results page](images/app/results-page.png)

Each event with results lists its swimmers by place, with their seed and final time. Ties share a place. Exhibition times are marked with an `x` and take no place. DQ, NS, DNF, DFS and SCR come last with their code, and a DQ's reason is printed under it. Events without results yet are left out, so you can print results during the meet. A [combined event](meet-setup.md#combined-events) has a table per group, each with its own places. Until an event's results are made official (see [Official results](run.md#official-results)), it's marked **Unofficial results**. See [Running the meet](run.md).

## Lane timer sheets

![A lane timer sheet](images/app/lane-sheet-page.png)

Each lane gets its own page, listing every heat swum in that lane in order: event, heat, swimmer and team, with room to write three watch times. Only **seeded** events are included, because their heats are fixed. Events with entries that aren't seeded yet are listed at the start of the first page, so seed them before printing.

## Results by team

A page per team with results, with its points so far under its name. Each swimmer (with their age) has a table of their swims: event, time (or DQ, NS…), place and points, with any record broken, standard achieved or DQ reason under the swim. Prelims, finals and other rounds are named under the swim. The team's relays come last, with their swimmers. Hand it to coaches at the end of the meet.

## Standards achieved

By team, every swimmer who made a [time standard](standards.md) at this meet, with each swim and the hardest standard it made, and a summary next to their name such as `BB ×2, A`. Relays and invalid swims (DQ, NS…) don't count. Teams follow one another without a page break.

## Entries by team

A page per team, listing each swimmer (with their age) and their events with seed times, and heat and lane once seeded, then the team's relays with their swimmers. Send it to coaches to check their entries before the meet. A team's contact details (see [Teams](meet-setup.md#teams)) are printed under its name.

## Invoices

![The top of an invoice page](images/app/invoice-page.png)

A page per team with entries, with the team's contact details if it has them, using the **Entry fees** in meet setup (see [Meet setup](meet-setup.md#meet-setup)): individual entries, relay entries, the athlete surcharge, the team fee and late entries, each with its quantity, price and amount, and the total. Every entry counts, including scratches and exhibition swims, as entry fees are usually owed once entered.

## Award labels

![The top of a sheet of award labels](images/app/labels-page.png)

One label for each placed swimmer, in swimming order, with the place, the swimmer (or relay), their team, the event, the time, and the meet. Choose **Places 1–3**, **1–6**, **1–8** or **Every place**. Ties get a label each, with the same place. DQs and exhibition swims get none.

**High-Point Labels** prints one label for each of the top [high-point swimmers](scores.md#high-point-awards) in each gender and age group, with the award (**High point · Girls 9-10 · 1st**), the swimmer, their team, their points and the meet. Choose **The winner**, **The top 3**, **The top 5** or **Everyone who scored**. Tied swimmers each get one.

Labels are laid out for standard label sheets:

- **US Letter**: 3 columns × 10 rows (Avery 5160 / 8160 and compatible, 2⅝″ × 1″).
- **A4**: 3 columns × 7 rows (Avery L7160 and compatible, 63.5 × 38.1 mm).

> **Tip:** Print one page on plain paper first and hold it against a label sheet to check it lines up. In the print window, set the scale to 100% ("actual size"), not "fit to page".

> **Note:** Reports use the Liberation Sans font, which is built in and saved inside each PDF, so the PDF looks the same on any computer. It covers Latin letters, including Central European ones (é, ñ, ß, Ł, Ş, ő…), Vietnamese, Greek and Cyrillic. Characters it doesn't have, such as Chinese, Japanese or Korean, print as `?`.

> **Tip:** The printed heat sheet matches the **Heat sheet** tab on the **Events** screen, so you can check an event on screen before printing.
