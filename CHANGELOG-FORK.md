# What Mirador changes

What is different in Mirador for Android from [Nimbra](https://github.com/nimbra-mail/android), which it is based on,
test version by test version. [CHANGELOG.md](CHANGELOG.md) has everything in the app, in more words.

A change goes under Unreleased as it lands, in words for the people who use the app. `scripts/play-testing` puts the
build's name over that section when it makes one.

## [Unreleased]

## [0.1.0 (27010217)] - 2027-01-02

### New

- **Notifications on time.** To save battery, Android holds back checks for new mail while your phone rests, so
  notifications can come hours late. Settings › Notifications now says so while that is the case, and opens Android's
  battery settings, where choosing Unrestricted ends it.

### Fixed

- **Focused and Other keep up by themselves.** New mail a background check finds is in both lists when you open Mirador,
  and in All inboxes. They no longer wait for every account to answer, and Other no longer starts to load only when you
  switch to it.

## [0.1.0 (26123119)] - 2026-12-31

### New

- **Set up a computer from your phone.** The new computer shows a code, you scan it under Settings › Set up a computer,
  and the accounts you pick arrive there signed in, over your own network and encrypted.

## [0.1.0 (26123115)] - 2026-12-31

The first test version of Mirador for Android. It has everything in Nimbra for Android, and:

### New

- **A calendar beside your mail.** Month, days and agenda, with events, guests, reminders and invitations answered where
  you read them. Microsoft 365, Google (with an app password), iCloud, Fastmail and any other CalDAV server, a calendar
  shared by link, or one kept only on this phone.
- **Bring your accounts over from your computer.** Scan the code the desktop app shows, and they arrive signed in, over
  your own network. Accounts you add there later can follow.
- **A sidebar on phones.** Your mailboxes and a slim strip of icons slide out from the left, or keep the bar at the
  bottom: Settings › Appearance › Navigation.
- **Focused and Other.** One switch splits every inbox into mail from people and mail about you, and newsletters, offers
  and lists: Settings › Appearance › Focused inbox.
- **Remote images wait until you ask.**
- **Filters that say exactly which mail**, with patterns, exceptions and what mail must not have, made from a message or
  from scratch. They follow a folder you rename.
- **Reply and forward from the list.** Touch and hold a conversation.
- **Folders inside Inbox.** Touch and hold Inbox for New folder inside.
- **Encrypted DNS, and who answers it.** Seven servers, or one of your own.
- **Its own look.** A new icon, a sealed envelope, with others to pick from in Settings › Appearance › App icon.

### Changed

- **Nobody counts.** Nimbra's usage counts and its push server are taken out. New mail comes with the background check,
  and when you open Mirador.
- **Flat colors everywhere**, and label icons in one color or several.

### Fixed

- **Snoozing on Android 10 and 11** no longer closes the app.
