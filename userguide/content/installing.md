# Installing One Meet

One Meet installs like any other desktop app. Everything it needs is included in the installer, so you don't have to install Java or anything else first.

## System requirements

| | Minimum |
|---|---|
| Windows | Windows 10 or 11, 64-bit |
| macOS | macOS 12 Monterey or later, Apple silicon or Intel |
| Linux | 64-bit Debian, Ubuntu, Fedora or similar, with a desktop environment |
| Memory | 4 GB RAM |
| Disk space | 300 MB |
| Screen | 1366 × 768 or larger |

No internet connection is needed to install or run One Meet.

## Windows

1. Double-click the `OneMeet-<version>.msi` file.
2. Follow the installer. You can choose the install folder.
3. Start **One Meet** from the Start menu.

One Meet installs for your user account only, so you **don't need administrator rights**. That helps on club and school laptops.

> **Note:** Windows may show "Windows protected your PC" because this preview isn't signed yet. Choose **More info → Run anyway**.

## macOS

1. Open the `OneMeet-<version>.dmg` file.
2. Drag **One Meet** into the **Applications** folder.
3. Start One Meet from Applications or Launchpad.

> **Note:** This preview isn't notarized by Apple yet. The first time you open it, right-click (or Control-click) the app, choose **Open**, then choose **Open** again.

## Linux

On Debian or Ubuntu, install the `.deb` package:

```
sudo apt install ./onemeet_<version>_amd64.deb
```

On Fedora or openSUSE, install the `.rpm` package:

```
sudo dnf install ./OneMeet-<version>.x86_64.rpm
```

One Meet then appears in your applications menu.

## Opening meets by double-clicking

The installer links `.onemeet` files to One Meet. Double-click a meet file in File Explorer, Finder or your file manager, and it opens in One Meet.

## Upgrading

Install the new version over the old one. Your meet files and your list of recent meets are kept. Meets from an older version are upgraded automatically when you open them. See [Meet files](meet-files.md#opening-meets-from-older-versions).
