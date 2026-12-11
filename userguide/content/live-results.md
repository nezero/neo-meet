# Live results

Spectators, coaches and swimmers can follow the meet on their phones as it runs: the sessions and events,
who's in each heat and lane, results as they're typed, and team scores. One Meet publishes them from the
laptop running the meet; there's nothing to install on the phones.

There are three ways to publish:

- **This computer's network**: phones on the pool's Wi-Fi, no internet needed.
- **The internet**: an address anyone can open anywhere, through a One Meet results server.
- **A folder**: for your own website or a shared folder.

> **Note:** A Live Results app for Android and iPhone is planned; it will open a meet by scanning the
> same QR code. Today, people follow the meet in their phone's browser.

## Going live

1. Open the meet.
2. Choose **File → Go Live…** (or search "go live" with <kbd>Ctrl</kbd>+<kbd>K</kbd>).
3. Choose where to publish (see below) and whether DQ reasons are shown.
4. Click **Go live**.

![The Go live dialog](images/app/go-live.png)

Once the meet is live, the dialog shows where to find the results, with a **QR code** of the address, and
how publishing is going. **Live** appears in the left-hand bar of every window. Click it to see the address again or to stop.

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
- People scan the QR code with the phone's camera, or type the address into the phone's browser. Turn
  the laptop's screen towards them, or write the address on the board or the heat sheet.
- If the laptop is on two networks (Wi-Fi and a cable), it shows both addresses. Choose under
  **QR code for** which one the code shows: the one on the pool's Wi-Fi.
- The first time, your computer may ask whether One Meet can accept connections. Allow it on the
  pool's (private) network.
- **Port** is the number at the end of the address. Change it only if One Meet says 8080 is already in
  use.

> **Tip:** If a phone can't open the page, check it's on the same Wi-Fi (not mobile data or a guest
> network that keeps devices apart), and that the laptop's firewall lets One Meet accept connections.

## Publishing on the internet

Choose **The internet**, and type the address of a One Meet results server, such as
`https://live.example.org`. Whoever runs the server gives you its address, and an **Access key** if it
needs one to publish a new meet.

![Going live on the internet](images/app/go-live-internet.png)

The first time a meet goes live, the server gives it its own address, such as
`https://live.example.org/meets/K7WQ3P/`. Share it: on the heat sheet, the club's website or social
media, or show its QR code for people to scan. Anyone can open it on any phone or computer.

![The meet's address on the results server](images/app/live-internet-dialog.png)

- **The address stays the same** each time the same meet file goes live from this computer, so links
  you've shared keep working all meet. A copy of the file, a moved or renamed file, or another computer
  gets a new address.
- **Updates arrive within seconds.** Pages check for changes every 5 seconds.
- **If the server loses the meet** (servers delete meets a while after they finish, usually 30 days),
  One Meet sends the whole meet again the next time it changes, under the same address.
- **New address…** gives the meet a new address, and the old one stops updating. Use it if the address
  was shared with people who shouldn't have it, or if One Meet says the server doesn't know the meet.
- The laptop needs an internet connection. If it drops, One Meet keeps the meet running and sends the
  changes when it's back (see [If publishing fails](#if-publishing-fails)).
- The server's front page lists the meets that are live today, for people who don't have the link.

> **Note:** Only One Meet on the computer that went live can change a meet's results on the server: it
> holds a private key for that meet, kept on this computer.

### Servers with copies

Some results servers keep copies of every meet with more than one hosting provider, so the results stay
up if one of them has an outage. You don't set anything up: the server tells One Meet where its copies
are, and One Meet keeps each one up to date on its own. The Live results dialog then shows how each copy
is doing.

- If one copy can't be reached, One Meet keeps publishing to the others and catches the missing one up
  when it's back. The left-hand bar shows **Offline** only when no copy can be reached.
- Which copy spectators see is up to whoever runs the server; the meet's address stays the same.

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

The page works on any phone, tablet or computer browser, in light or dark mode. It checks for changes
every 5 seconds and only downloads what changed.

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
