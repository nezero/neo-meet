# Live results

Spectators, coaches and swimmers can follow the meet on their phones as it runs: the sessions and events,
who's in each heat and lane, results as they're typed, and team scores. One Meet publishes them from the
laptop running the meet; there's nothing to install on the phones.

> **Note:** Phone apps for iOS and Android, and publishing over the internet, are planned. Today, results
> go to phones on the same network as the laptop, or into a folder.

## Going live

1. Open the meet.
2. Choose **File → Go Live…** (or search "go live" with <kbd>Ctrl</kbd>+<kbd>K</kbd>).
3. Choose where to publish (see below) and whether DQ reasons are shown.
4. Click **Go live**.

![The Go live dialog](images/app/go-live.png)

Once the meet is live, the dialog shows where to find the results and how publishing is going.
**Live** appears in the left-hand bar of every window. Click it to see the address again or to stop.

![Live results: the address to open and the status](images/app/live-results-dialog.png)

Every change you make, such as a result, a scratch, seeding or a corrected time, reaches the phones
within a few seconds. You don't need to do anything else while the meet runs.

Publishing stops when you click **Stop publishing**, close the meet, open another one, use
**File → Save As…**, or quit One Meet. Choose **File → Go Live…** again to carry on. Your choices are
remembered on this computer, so going live again is one click.

## Phones on the pool's network

Choose **This computer's network**. One Meet runs a small web server on the laptop and shows its
address, for example `http://192.168.1.20:8080/`.

- Phones must be on the **same Wi-Fi** as the laptop. No internet is needed.
- People type the address into the phone's browser. Write it on the board or print it on the heat sheet.
- The first time, your computer may ask whether One Meet can accept connections. Allow it on the
  pool's (private) network.
- **Port** is the number at the end of the address. Change it only if One Meet says 8080 is already in
  use.

> **Tip:** If a phone can't open the page, check it's on the same Wi-Fi (not mobile data or a guest
> network that keeps devices apart), and that the laptop's firewall lets One Meet accept connections.

## Publishing into a folder

Choose **A folder**, then **Choose folder…**. One Meet writes the results page (`index.html`) and its
data files into it, and keeps them up to date. Use it for:

- a folder that a web host serves, to put the results on your club's website;
- a shared or synced folder (a network drive, Dropbox, OneDrive), so another computer can show them.

The folder must already exist. If it disappears (for example a USB drive is unplugged), One Meet says
so and keeps trying.

> **Note:** The results page reads its data files from the same place, so open it through a web server.
> Double-clicking `index.html` on a computer doesn't show the results.

## What spectators see

The page works on any phone, tablet or computer browser, in light or dark mode, and refreshes itself
every 10 seconds.

- **Events**: every session and event in swimming order, with each event's estimated start time (as on
  the heat sheet) and how it's getting on: Not seeded, Seeded, Swimming (heat 2 of 5), Done or Official.
  **Now swimming** shows the heat after the last one with results.
- **An event**: its results with places (marked unofficial until the referee makes them official), then
  each heat with its lanes, swimmers, seed times and times.
- **Scores**: team scores, as on the [Scores screen](scores.md), when the meet keeps them.

![The events list on a phone](images/live-viewer-events.png) ![An event's results and heats on a phone](images/live-viewer-event.png)

## What's published

Only what a printed heat sheet or results sheet shows: swimmers' names (in the name style of
**File → Preferences…**), ages, teams, seed times, times, places, splits, records broken and time
standards achieved.

Never published: birth dates, registration numbers, team contacts, fees, check-in and lane timers'
watch times.

**DQ reasons** are hidden unless you choose **Shown**: a disqualified swim then shows the rule and
reason, as on the printed results. Otherwise it shows only **DQ**.

## If publishing fails

The left-hand bar shows **Offline** in red, and the Live results dialog says why and how many updates
are waiting. One Meet keeps trying, waiting a little longer each time (up to a minute), and sends
everything once it can. Running the meet isn't affected: results are saved in the meet file as usual.
