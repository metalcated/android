# Test versions of Mirador for Android

How a build gets to the people who test it, through Google Play's internal testing. Nothing here puts Mirador on Google
Play for everyone: that is a step of its own in Play Console.

```sh
scripts/play-testing --dry-run   # tests, builds and checks the app bundle, and tags nothing
scripts/play-testing             # the same from main, and tags the source
```

Then the bundle in `build/play` goes to [Play Console](https://play.google.com/console): Mirador Mail › Test and release
› Testing › Internal testing › Create new release. Only the testers on that track's list get it, within minutes.

Each build is tagged `play-<version>-<build>`, so a tester finds the source of what they have. No release is made on
GitHub. Notes go under Unreleased in [CHANGELOG-FORK.md](../CHANGELOG-FORK.md) as changes land, and the script puts the
build's name over them. The build number is the hour it was made: Google takes one bundle per number, so one an hour.

## One-time setup

1. **Sign-in**: `mirador.microsoftClientId` in `local.properties` ([development.md](development.md), "Sign-in").
2. **The upload key**: `scripts/play-testing --make-key` puts it in `~/.config/mirador/android-upload`. It tells Google
   that a bundle is metalcated's. Keep a copy in a password manager; a lost one can be replaced in Play Console.
3. **The app's record** in Play Console: Mirador Mail, `dev.metalcated.mirador`. It exists. The first release asks how
   to sign: leave it to Google.

## Signing, and a copy that is there already

Google signs what phones get from it, with a key it keeps. Android updates an app only from the same signer, so a copy
installed any other way can't become the one from Google Play: remove it first, and with it the accounts and mail kept
on that phone. **Scan code from computer** brings the accounts back.

## Testers

- **Internal testing**: up to 100 people, by the address of their Google account. No review by Google, as a rule.
- **Closed testing** comes before Google lets a personal developer account publish for everyone.
- Play Console asks about exact alarms before the app is out for more people than that: Mirador has `USE_EXACT_ALARM`
  because its calendar shows events' reminders, one of the two uses Google allows.
- What Play Console shows about testers is in `docs/privacy.md` in mirador-desktop.

## The license

Mirador is a modified version of Nimbra, under the GPL with [an exception for app stores](../APP_STORE_EXCEPTION.md).
A build says so in Settings › About, with the credit and where its source is. Keep both.
